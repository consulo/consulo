/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeEditor.printing;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.progress.ProgressBuilderFactory;
import consulo.application.progress.ProgressIndicator;
import consulo.codeEditor.Editor;
import consulo.codeEditor.SelectionModel;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.component.ProcessCanceledException;
import consulo.dataContext.DataContext;
import consulo.language.editor.action.PrintOption;
import consulo.language.psi.PsiBinaryFile;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiPackageHelper;
import consulo.language.psi.PsiReference;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.virtualFileSystem.VirtualFile;
import consulo.webBrowser.BrowserUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

class ExportToHTMLManager {
    private static final Logger LOG = Logger.getInstance(ExportToHTMLManager.class);

    /**
     * What there is to export where the action was invoked.
     */
    private record Source(
        @Nullable PsiFile file,
        @Nullable String fileName,
        @Nullable PsiDirectory directory,
        @Nullable String directoryName
    ) {
    }

    /**
     * A part of the text of a file.
     */
    private record Segment(int start, int end, int firstLine) {
    }

    /**
     * @param path  what to open in the browser, null when nothing was exported
     * @param error the last file which could not be written
     */
    private record Result(@Nullable String path, @Nullable FileNotFoundException error) {
    }

    private ExportToHTMLManager() {
    }

    /**
     * Asks what to export, and exports it under a progress.
     */
    @RequiredUIAccess
    static void executeExport(Project project, DataContext dataContext) {
        PsiElement element = dataContext.getData(PsiElement.KEY);
        PsiFile file = dataContext.getData(PsiFile.KEY);
        Editor editor = dataContext.getData(Editor.KEY);

        CoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(project.coroutineContext()),
            () -> Coroutine
                .first(ReadLock.<Object, Source>apply(ignored -> findSource(element, file)))
                .then(UIAction.<Source, Object>apply(source -> {
                    showDialog(project, source, editor);
                    return null;
                }))
        );
    }

    @RequiredReadAction
    private static Source findSource(@Nullable PsiElement element, @Nullable PsiFile file) {
        VirtualFile virtualFile = file != null && file.isValid() ? file.getVirtualFile() : null;
        PsiDirectory parent = virtualFile == null ? null : file.getContainingDirectory();
        // the pages are laid out by the directories of the files
        boolean hasFile = parent != null;
        PsiDirectory directory = element instanceof PsiDirectory psiDirectory && psiDirectory.isValid() ? psiDirectory : parent;
        return new Source(
            hasFile ? file : null,
            hasFile ? virtualFile.getName() : null,
            directory,
            directory == null ? null : directory.getVirtualFile().getPresentableUrl()
        );
    }

    @RequiredUIAccess
    private static void showDialog(Project project, Source source, @Nullable Editor editor) {
        if (project.isDisposed()) {
            return;
        }

        boolean textSelected =
            source.file() != null && editor != null && !editor.isDisposed() && editor.getSelectionModel().hasSelection();
        ExportToHTMLDialogDescriptor descriptor =
            new ExportToHTMLDialogDescriptor(project, source.fileName(), source.directoryName(), textSelected);
        UIAccess uiAccess = UIAccess.current();
        project.getApplication().getInstance(DialogService.class)
            .build(project, descriptor)
            .showAsync()
            .whenCompleteAsync((value, error) -> {
                if (error == null && !project.isDisposed()) {
                    PsiDocumentManager.getInstance(project).performWhenAllCommitted(() -> export(project, source, editor, uiAccess));
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private static void export(Project project, Source source, @Nullable Editor editor, UIAccess uiAccess) {
        ExportToHTMLSettings settings = ExportToHTMLSettings.getInstance(project);
        int scope = settings.getPrintScope();
        PsiFile file = source.file();
        PsiDirectory directory = source.directory();
        if (scope == PrintSettings.PRINT_DIRECTORY ? directory == null : file == null) {
            return;
        }

        Segment segment = scope == PrintSettings.PRINT_SELECTED_TEXT ? getSelection(editor) : null;
        project.getApplication().getInstance(ProgressBuilderFactory.class)
            .newProgressBuilder(project, CodeEditorLocalize.exportToHtmlTitle())
            .modal()
            .cancelable()
            .execute(uiAccess, () -> Coroutine.first(CodeExecution.<Object, Result>apply((ignored, continuation) ->
                scope == PrintSettings.PRINT_DIRECTORY
                    ? exportDirectory(project, settings, directory, ProgressIndicator.from(continuation))
                    : exportFile(project, settings, file, segment)
            )))
            .whenCompleteAsync((result, error) -> {
                if (error != null) {
                    handleError(error);
                    return;
                }
                if (settings.OPEN_IN_BROWSER && result.path() != null) {
                    BrowserUtil.browse(result.path());
                }
                if (result.error() != null) {
                    MessageBoxes.okError(CodeEditorLocalize.fileNotFound(result.error().getMessage())).showAsync(project);
                }
            }, uiAccess);
    }

    private static void handleError(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (!(cause instanceof ProcessCanceledException) && !(cause instanceof CancellationException)) {
            LOG.error(cause);
        }
    }

    @RequiredUIAccess
    private static @Nullable Segment getSelection(@Nullable Editor editor) {
        if (editor == null || editor.isDisposed()) {
            return null;
        }
        SelectionModel selection = editor.getSelectionModel();
        if (!selection.hasSelection()) {
            return null;
        }
        int start = selection.getSelectionStart();
        return new Segment(start, selection.getSelectionEnd(), editor.getDocument().getLineNumber(start));
    }

    private static Result exportFile(Project project, ExportToHTMLSettings settings, PsiFile file, @Nullable Segment segment) {
        try {
            return project.getApplication().runReadAction(() -> {
                if (!file.isValid()) {
                    return new Result(null, null);
                }
                String outputDirectory = constructOutputDirectory(file.getContainingDirectory(), settings.OUTPUT_DIRECTORY);
                HTMLTextPainter textPainter = new HTMLTextPainter(file, project, outputDirectory, settings.PRINT_LINE_NUMBERS);
                if (segment != null) {
                    textPainter.setSegment(segment.start(), segment.end(), segment.firstLine());
                }
                textPainter.paint(null, file.getFileType());
                return new Result(textPainter.getHTMLFileName(), null);
            });
        }
        catch (FileNotFoundException e) {
            return new Result(null, e);
        }
    }

    private static Result exportDirectory(
        Project project,
        ExportToHTMLSettings settings,
        PsiDirectory directory,
        ProgressIndicator progressIndicator
    ) {
        List<PsiFile> files = new ArrayList<>();
        try {
            project.getApplication().runReadAction(() -> {
                if (directory.isValid()) {
                    addFiles(directory, files, settings.isIncludeSubdirectories(), settings.OUTPUT_DIRECTORY);
                }
                return null;
            });
        }
        catch (FileNotFoundException e) {
            return new Result(null, e);
        }

        Map<PsiFile, PsiFile> filesMap = new HashMap<>();
        for (PsiFile file : files) {
            filesMap.put(file, file);
        }

        FileNotFoundException error = null;
        for (int i = 0; i < files.size(); i++) {
            progressIndicator.checkCanceled();
            PsiFile file = files.get(i);
            progressIndicator.setText(CodeEditorLocalize.exportToHtmlGeneratingFileProgress(getHTMLFileName(file)));
            progressIndicator.setFraction((double) i / files.size());
            try {
                exportFileOfDirectory(project, settings, file, filesMap);
            }
            catch (FileNotFoundException e) {
                // the other files are still worth to be exported
                error = e;
            }
        }
        String path = ReadAction.compute(() -> directory.isValid() ? getOutputDirectory(directory, settings.OUTPUT_DIRECTORY) : null);
        return new Result(path, error);
    }

    private static void exportFileOfDirectory(
        Project project,
        ExportToHTMLSettings settings,
        PsiFile file,
        Map<PsiFile, PsiFile> filesMap
    ) throws FileNotFoundException {
        project.getApplication().runReadAction(() -> {
            if (file instanceof PsiBinaryFile || !file.isValid()) {
                return null;
            }

            TreeMap<Integer, PsiReference> references = new TreeMap<>();
            project.getApplication().getExtensionPoint(PrintOption.class).forEach(option -> {
                TreeMap<Integer, PsiReference> found = option.collectReferences(file, filesMap);
                if (found != null) {
                    references.putAll(found);
                }
            });

            String outputDirectory = constructOutputDirectory(file.getContainingDirectory(), settings.OUTPUT_DIRECTORY);
            HTMLTextPainter textPainter = new HTMLTextPainter(file, project, outputDirectory, settings.PRINT_LINE_NUMBERS);
            textPainter.paint(references, file.getFileType());
            return null;
        });
    }

    @RequiredReadAction
    private static String getOutputDirectory(PsiDirectory directory, String rootDirectory) {
        String qualifiedName = PsiPackageHelper.getInstance(directory.getProject()).getQualifiedName(directory, false);
        return qualifiedName.isEmpty() ? rootDirectory : rootDirectory + File.separator + qualifiedName.replace('.', File.separatorChar);
    }

    @RequiredReadAction
    private static String constructOutputDirectory(PsiDirectory directory, String rootDirectory) {
        String outputDirectory = getOutputDirectory(directory, rootDirectory);
        new File(outputDirectory).mkdirs();
        return outputDirectory;
    }

    @RequiredReadAction
    private static void addFiles(PsiDirectory directory, List<PsiFile> files, boolean recursive, String rootDirectory)
        throws FileNotFoundException {
        Collections.addAll(files, directory.getFiles());
        generateIndexHtml(directory, recursive, rootDirectory);
        if (recursive) {
            for (PsiDirectory subdirectory : directory.getSubdirectories()) {
                addFiles(subdirectory, files, true, rootDirectory);
            }
        }
    }

    @RequiredReadAction
    private static void generateIndexHtml(PsiDirectory directory, boolean recursive, String rootDirectory) throws FileNotFoundException {
        String indexHtmlName = constructOutputDirectory(directory, rootDirectory) + File.separator + "index.html";
        String title = PsiPackageHelper.getInstance(directory.getProject()).getQualifiedName(directory, true);
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(indexHtmlName), StandardCharsets.UTF_8)) {
            writer.write("<html><head><title>" + title + "</title></head><body>");
            if (recursive) {
                for (PsiDirectory subdirectory : directory.getSubdirectories()) {
                    String name = subdirectory.getName();
                    writer.write("<a href=\"" + name + "/index.html\"><b>" + name + "</b></a><br />");
                }
            }
            for (PsiFile file : directory.getFiles()) {
                if (!(file instanceof PsiBinaryFile)) {
                    writer.write("<a href=\"" + getHTMLFileName(file) + "\">" + file.getVirtualFile().getName() + "</a><br />");
                }
            }
            writer.write("</body></html>");
        }
        catch (FileNotFoundException e) {
            throw e;
        }
        catch (IOException e) {
            LOG.error(e);
        }
    }

    static String getHTMLFileName(PsiFile file) {
        return file.getVirtualFile().getName() + ".html";
    }
}
