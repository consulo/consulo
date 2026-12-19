/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.it.index;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.internal.TransferredWriteActionService;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.language.index.impl.internal.stub.StubUpdatingIndex;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.stub.FileBasedIndex;
import consulo.project.Project;
import consulo.undoRedo.CommandProcessor;
import consulo.virtualFileSystem.VirtualFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static consulo.it.index.ScanningTestSupport.awaitIdle;
import static consulo.it.index.ScanningTestSupport.findClasses;
import static consulo.it.index.ScanningTestSupport.findFile;
import static consulo.it.index.ScanningTestSupport.waitFor;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Several documents have unsaved text, which is indexed in memory, when their files change on disk in one refresh. What is
 * in memory is dropped then, and that must not take the classes of the files out of the stub indexes on disk: the classes are
 * the same before and after, so the update which follows does not add them again.
 */
@ExtendWith(HeadlessProjectExtension.class)
public class StubIndexTransientDataTest {
    private static final int FILES = 5;

    @Test
    public void classesOfUnsavedDocumentsSurviveChangesOnDisk(Application application, HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-stub-transient");
        Path src = ScanningTestSupport.createSandFiles(directory, FILES, "Foo");
        Project project = projects.open(directory);
        ScanningTestSupport.addContentRoot(project, directory);
        awaitIdle(project);
        waitFor("the classes are indexed", () -> missing(project).isEmpty());

        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        Disposable disposable = Disposable.newDisposable("StubIndexTransientDataTest");
        try {
            fileDocumentManager.overrideConflictResolution(FileDocumentManager.ConflictResolution.KEEP_MEMORY_CHANGES, disposable);

            List<Document> documents = new ArrayList<>();
            for (int i = 0; i < FILES; i++) {
                VirtualFile file = findFile(src.resolve("file" + i + ".sand"));
                Document document = ReadAction.compute(() -> fileDocumentManager.getDocument(file));
                assertThat(document).isNotNull();
                documents.add(document);
                String text = "\nclass Memory" + i + " {}\n";
                runWriteOnUIThread(application, () -> document.insertString(document.getTextLength(), text));
            }
            PsiDocumentManager psiDocumentManager = PsiDocumentManager.getInstance(project);
            waitFor("the documents are committed", () -> ReadAction.compute(() -> documents.stream().allMatch(psiDocumentManager::isCommitted)));
            waitFor("the unsaved classes are indexed in memory", () -> !findClasses(project, "Memory" + (FILES - 1)).isEmpty());
            assertThat(missing(project)).isEmpty();

            for (int i = 0; i < FILES; i++) {
                Files.writeString(src.resolve("file" + i + ".sand"), "class Foo" + i + " {}\nclass Disk" + i + " {}\n");
            }
            findFile(src).refresh(false, true);
            awaitIdle(project);

            // the files are right again: what was only in memory is given up
            runWriteOnUIThread(application, () -> documents.forEach(fileDocumentManager::reloadFromDisk));

            waitFor("the documents are committed", () -> ReadAction.compute(() -> documents.stream().allMatch(psiDocumentManager::isCommitted)));

            waitFor("the classes written to disk are indexed", () -> !findClasses(project, "Disk" + (FILES - 1)).isEmpty());
            assertThat(missing(project)).as("classes lost from the stub index").isEmpty();
        }
        finally {
            Disposer.dispose(disposable);
        }
    }

    @Test
    public void unsavedDocumentIsReindexedAfterIndexRebuild(Application application, HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-stub-rebuild");
        Path src = ScanningTestSupport.createSandFiles(directory, FILES, "Foo");
        Project project = projects.open(directory);
        ScanningTestSupport.addContentRoot(project, directory);
        awaitIdle(project);
        waitFor("the classes are indexed", () -> missing(project).isEmpty());

        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        VirtualFile file = findFile(src.resolve("file0.sand"));
        Document document = ReadAction.compute(() -> fileDocumentManager.getDocument(file));
        assertThat(document).isNotNull();
        runWriteOnUIThread(application, () -> document.insertString(document.getTextLength(), "\nclass Memory {}\n"));
        waitFor("the document is committed", () -> ReadAction.compute(() -> PsiDocumentManager.getInstance(project).isCommitted(document)));
        waitFor("the unsaved class is indexed in memory", () -> !findClasses(project, "Memory").isEmpty());

        FileBasedIndex.getInstance().requestRebuild(StubUpdatingIndex.INDEX_ID);
        awaitIdle(project);

        assertThat(fileDocumentManager.isDocumentUnsaved(document)).isTrue();
        waitFor("the classes on disk are indexed again", () -> missing(project).isEmpty());
        waitFor("the unsaved class is indexed again", () -> !findClasses(project, "Memory").isEmpty());

        runWriteOnUIThread(application, () -> fileDocumentManager.reloadFromDisk(document));
    }

    private static List<String> missing(Project project) {
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < FILES; i++) {
            if (findClasses(project, "Foo" + i).isEmpty()) {
                missing.add("Foo" + i);
            }
        }
        return missing;
    }

    private static void runWriteOnUIThread(Application application, Runnable change) {
        WriteAction.run(
            () -> application.getInstance(TransferredWriteActionService.class)
                .runOnEdtWithTransferredWriteActionAndWait(() -> CommandProcessor.getInstance().runUndoTransparentAction(change))
        );
    }
}
