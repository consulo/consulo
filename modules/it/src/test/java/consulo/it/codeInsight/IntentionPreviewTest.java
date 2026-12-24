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
package consulo.it.codeInsight;

import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.SideEffectGuard;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.document.Document;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.it.HeadlessUIThread;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewComputable;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.DiffInfo;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.Fragment;
import consulo.language.editor.impl.internal.intention.preview.IntentionPreviewDiffResult.HighlightingType;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.intention.BaseIntentionAction;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.QuickFixWrapper;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The preview of an intention runs it on a copy of the file, off the UI thread: the copy gives the diff, and the file
 * itself, and everything around it, stays as it was.
 *
 * @author VISTALL
 * @since 2026-12-24
 */
@ExtendWith(HeadlessProjectExtension.class)
public class IntentionPreviewTest {
    private static final String TEXT = "class Item {}\nclass Other {}\n";

    private static volatile boolean ourRunOnUIThread;
    private static volatile int ourSettingsChanges;

    @Test
    public void anIntentionIsPreviewedOnACopy(CodeInsightTestFixture fixture) throws Exception {
        ourRunOnUIThread = false;

        IntentionPreviewInfo info = preview(fixture, 6, (project, file) -> new RenameInDocument());

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        IntentionPreviewDiffResult diff = (IntentionPreviewDiffResult) info;
        assertThat(diff.getNewText()).isEqualTo("class Thing {}\nclass Other {}\n");
        assertThat(ourRunOnUIThread).isFalse();
        assertFileUntouched(fixture);

        assertThat(diff.getDiffs()).hasSize(1);
        DiffInfo chunk = diff.getDiffs().getFirst();
        assertThat(chunk.fileText()).isEqualTo("class Thing {}");
        assertThat(chunk.startLine()).isZero();
        assertThat(chunk.fragments()).containsExactly(new Fragment(HighlightingType.UPDATED, 6, 11));
    }

    /**
     * The document managers of all the open projects hear of a change of the copy.
     */
    @Test
    public void anotherOpenProjectIsNoObstacle(CodeInsightTestFixture fixture, HeadlessProjects projects) throws Exception {
        Project other = projects.open();
        HeadlessProjects.awaitIdle(other);

        IntentionPreviewInfo info = preview(fixture, 6, (project, file) -> new RenameInDocument());

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertFileUntouched(fixture);
    }

    @Test
    public void aQuickFixIsPreviewedOnTheElementOfTheCopy(CodeInsightTestFixture fixture) throws Exception {
        IntentionPreviewInfo info = preview(fixture, 21, (project, file) -> {
            ProblemDescriptor descriptor = InspectionManager.getInstance(project).newProblemDescriptor(LocalizeValue.of("problem"))
                .range(file.findElementAt(20))
                .highlightType(ProblemHighlightType.WARNING)
                .onTheFly(true)
                .withFix(new RenameFix())
                .create();
            return QuickFixWrapper.wrap(descriptor, 0);
        });

        assertThat(info).isInstanceOf(IntentionPreviewDiffResult.class);
        assertThat(((IntentionPreviewDiffResult) info).getNewText()).isEqualTo("class Item {}\nclass Thing {}\n");
        assertFileUntouched(fixture);
    }

    @Test
    public void anActionWhichIsNotAWriteIsNotRun(CodeInsightTestFixture fixture) throws Exception {
        ourSettingsChanges = 0;

        IntentionPreviewInfo info = preview(fixture, 6, (project, file) -> new ChangeSettings());

        assertThat(info).isSameAs(IntentionPreviewInfo.EMPTY);
        assertThat(ourSettingsChanges).isZero();
        assertFileUntouched(fixture);
    }

    @Test
    public void nothingIsLeftForLaterByAPreview(CodeInsightTestFixture fixture) {
        assertThatThrownBy(() -> SideEffectGuard.computeWithoutSideEffects(() -> {
            Application.get().invokeLater(() -> ourSettingsChanges++);
            return null;
        })).isInstanceOf(SideEffectGuard.SideEffectNotAllowedException.class);
    }

    private interface ActionFactory {
        IntentionAction create(Project project, PsiFile file);
    }

    private static IntentionPreviewInfo preview(CodeInsightTestFixture fixture, int offset, ActionFactory factory) throws Exception {
        PsiFile file = fixture.configureByText("some.sand", TEXT);
        Project project = fixture.getProject();
        HeadlessProjects.awaitIdle(project);
        Document document = fixture.getDocument();

        Editor editor = HeadlessUIThread.compute(() -> {
            Editor created = EditorFactory.getInstance().createEditor(document, project);
            created.getCaretModel().moveToOffset(offset);
            return created;
        });
        try {
            return ReadAction.compute(() -> new IntentionPreviewComputable(
                project,
                factory.create(project, file),
                file,
                editor,
                IntentionPreviewComputable.OFFSET_FROM_EDITOR
            ).call());
        }
        finally {
            HeadlessUIThread.run(() -> EditorFactory.getInstance().releaseEditor(editor));
        }
    }

    private static void assertFileUntouched(CodeInsightTestFixture fixture) {
        assertThat(fixture.getDocument().getText()).isEqualTo(TEXT);
        assertThat(ReadAction.<String, RuntimeException>compute(() -> fixture.getFile().getText())).isEqualTo(TEXT);
    }

    private static void rename(Project project, Document document, PsiElement element) {
        if (HeadlessUIThread.isUIThread()) {
            ourRunOnUIThread = true;
        }
        document.replaceString(element.getTextRange().getStartOffset(), element.getTextRange().getEndOffset(), "Thing");
        PsiDocumentManager.getInstance(project).commitDocument(document);
    }

    private static final class RenameInDocument extends BaseIntentionAction {
        private RenameInDocument() {
            setText(LocalizeValue.of("Rename to Thing"));
        }

        @Override
        public boolean isAvailable(Project project, Editor editor, PsiFile file) {
            return true;
        }

        @Override
        public void invoke(Project project, Editor editor, PsiFile file) {
            rename(project, editor.getDocument(), file.findElementAt(editor.getCaretModel().getOffset()));
        }
    }

    private static final class RenameFix implements LocalQuickFix {
        @Override
        public LocalizeValue getName() {
            return LocalizeValue.of("Rename to Thing");
        }

        @Override
        public void applyFix(Project project, ProblemDescriptor descriptor) {
            PsiElement element = descriptor.getPsiElement();
            rename(project, element.getContainingFile().getFileDocument(), element);
        }
    }

    private static final class ChangeSettings extends BaseIntentionAction {
        private ChangeSettings() {
            setText(LocalizeValue.of("Change settings"));
        }

        @Override
        public boolean isAvailable(Project project, Editor editor, PsiFile file) {
            return true;
        }

        @Override
        public boolean startInWriteAction() {
            return false;
        }

        @Override
        public void invoke(Project project, Editor editor, PsiFile file) {
            ourSettingsChanges++;
        }
    }
}
