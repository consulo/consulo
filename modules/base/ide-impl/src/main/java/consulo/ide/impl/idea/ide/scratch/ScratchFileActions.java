// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.ide.scratch;

import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.dataContext.DataContext;
import consulo.externalService.statistic.FeatureUsageTracker;
import consulo.language.editor.util.IdeView;
import consulo.language.Language;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.file.LanguageFileType;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.plain.PlainTextLanguage;
import consulo.language.psi.*;
import consulo.language.scratch.RootType;
import consulo.language.scratch.ScratchFileCreationHelper;
import consulo.language.scratch.ScratchFileService;
import consulo.language.util.LanguageUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.JBIterable;
import consulo.util.io.FileUtil;
import consulo.util.io.PathUtil;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.PerFileMappings;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static consulo.util.lang.function.Predicates.not;
import static consulo.util.lang.function.Predicates.notNull;

/**
 * @author ignatov
 */
public class ScratchFileActions {
    private static int ourCurrentBuffer = 0;

    private static int nextBufferIndex() {
        ourCurrentBuffer = (ourCurrentBuffer % Registry.intValue("ide.scratch.buffers")) + 1;
        return ourCurrentBuffer;
    }

    public static class NewBufferAction extends LegacyDumbAwareAction {
        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabledAndVisible(e.hasData(Project.KEY) && Registry.intValue("ide.scratch.buffers") > 0);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            Project project = e.getRequiredData(Project.KEY);
            ScratchFileCreationHelper.Context context = createContext(e, project);
            context.filePrefix = "buffer";
            context.createOption = ScratchFileService.Option.create_if_missing;
            context.fileCounter = ScratchFileActions::nextBufferIndex;
            if (context.language == null) {
                context.language = PlainTextLanguage.INSTANCE;
            }
            doCreateNewScratch(project, context);
        }
    }

    
    @RequiredReadAction
    static ScratchFileCreationHelper.Context createContext(AnActionEvent e, Project project) {
        PsiFile file = e.getData(PsiFile.KEY);
        Editor editor = e.getData(Editor.KEY);
        if (file == null && editor != null) {
            // see data provider in consulo.desktop.awt.diff.impl.internal.TextEditorHolder
            file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        }

        ScratchFileCreationHelper.Context context = new ScratchFileCreationHelper.Context();
        context.text = StringUtil.notNullize(getSelectionText(editor));
        if (!context.text.isEmpty()) {
            context.language = getLanguageFromCaret(project, editor, file);
            checkLanguageAndTryToFixText(project, context, e.getDataContext());
        }
        else {
            context.text = StringUtil.notNullize(e.getData(PlatformDataKeys.PREDEFINED_TEXT));
        }
        context.dataProvider = e.getDataContext();
        return context;
    }

    @RequiredUIAccess
    static PsiFile doCreateNewScratch(Project project, ScratchFileCreationHelper.Context context) {
        FeatureUsageTracker.getInstance().triggerFeatureUsed("scratch");
        Language language = Objects.requireNonNull(context.language);
        if (context.fileExtension == null) {
            LanguageFileType fileType = language.getAssociatedFileType();
            context.fileExtension = fileType == null ? "" : fileType.getDefaultExtension();
        }
        ScratchFileCreationHelper.forLanguage(language).beforeCreate(project, context);

        IdeView ideView = context.dataProvider.getData(IdeView.KEY);
        VirtualFile dir = ideView != null
            ? PsiUtilCore.getVirtualFile(ArrayUtil.getFirstElement(ideView.getDirectories())) : null;
        RootType rootType = dir == null ? null : ScratchFileService.findRootType(dir);
        String relativePath = rootType != ScratchRootType.getInstance() ? ""
            : FileUtil.getRelativePath(ScratchFileService.getInstance().getRootPath(rootType), dir.getPath(), '/');

        String fileName = (StringUtil.isEmpty(relativePath) ? "" : relativePath + "/") +
            PathUtil.makeFileName(ObjectUtil.notNull(context.filePrefix, "scratch") +
                (context.fileCounter != null ? context.fileCounter.get() : ""), context.fileExtension);
        VirtualFile file = ScratchRootType.getInstance().createScratchFile(project, fileName, language, context.text, context.createOption);
        if (file == null) {
            return null;
        }

        NavigationRunner.navigate(project, PsiNavigationSupport.getInstance().createNavigatable(project, file, context.caretOffset), true);
        PsiFile psiFile = PsiManager.getInstance(project).findFile(file);
        if (ideView != null && psiFile != null) {
            ideView.selectElement(psiFile, null);
        }
        return psiFile;
    }

    private static void checkLanguageAndTryToFixText(
        Project project,
        ScratchFileCreationHelper.Context context,
        DataContext dataContext
    ) {
        if (context.language == null) {
            return;
        }
        ScratchFileCreationHelper handler = ScratchFileCreationHelper.forLanguage(context.language);
        if (handler.prepareText(project, context, dataContext)) {
            return;
        }

        PsiFile psiFile = ScratchFileCreationHelper.parseHeader(project, context.language, context.text);
        PsiErrorElement firstError = SyntaxTraverser.psiTraverser(psiFile).traverse().filter(PsiErrorElement.class).first();
        // heuristics: first error must not be right under the file PSI
        // otherwise let the user choose the language manually
        if (firstError != null && firstError.getParent() == psiFile) {
            context.language = null;
        }
    }

    static @Nullable String getSelectionText(@Nullable Editor editor) {
        if (editor == null) {
            return null;
        }
        return editor.getSelectionModel().getSelectedText();
    }

    @RequiredReadAction
    static @Nullable Language getLanguageFromCaret(Project project, @Nullable Editor editor, @Nullable PsiFile psiFile) {
        if (editor == null || psiFile == null) {
            return null;
        }
        Caret caret = editor.getCaretModel().getPrimaryCaret();
        int offset = caret.getOffset();
        PsiElement element = InjectedLanguageManager.getInstance(project).findInjectedElementAt(psiFile, offset);
        PsiFile file = element != null ? element.getContainingFile() : psiFile;
        Language language = file.getLanguage();
        return language;
    }

    public static class LanguageAction extends LegacyDumbAwareAction {
        @Override
        public void update(AnActionEvent e) {
            Project project = e.getData(Project.KEY);
            JBIterable<VirtualFile> files = JBIterable.of(e.getData(VirtualFile.KEY_OF_ARRAY));
            if (project == null || files.isEmpty()) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }

            Predicate<VirtualFile> isScratch = fileFilter(project);
            if (!files.filter(not(isScratch)).isEmpty()) {
                e.getPresentation().setEnabledAndVisible(false);
                return;
            }
            Set<Language> languages = files.filter(isScratch).map(fileLanguage(project)).filter(notNull()).addAllTo(new LinkedHashSet<>());
            LocalizeValue langName = languages.size() == 1 ? languages.iterator().next().getDisplayName() : LocalizeValue.localizeTODO(languages.size() + " different");
            e.getPresentation().setText(String.format("Change %s (%s)…", getLanguageTerm(), langName));
            e.getPresentation().setEnabledAndVisible(true);
        }

        protected String getLanguageTerm() {
            return "Language";
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            Project project = e.getRequiredData(Project.KEY);
            JBIterable<VirtualFile> files = JBIterable.of(e.getData(VirtualFile.KEY_OF_ARRAY)).filter(fileFilter(project));
            if (files.isEmpty()) {
                return;
            }
            actionPerformedImpl(e, project, "Change " + getLanguageTerm(), files);
        }

        protected Predicate<VirtualFile> fileFilter(Project project) {
            return file -> !file.isDirectory() && ScratchRootType.getInstance().containsFile(file);
        }

        protected Function<VirtualFile, Language> fileLanguage(Project project) {
            return new Function<>() {
                ScratchFileService fileService = ScratchFileService.getInstance();

                @Override
                public Language apply(VirtualFile file) {
                    Language lang = fileService.getScratchesMapping().getMapping(file);
                    return lang != null ? lang : LanguageUtil.getLanguageForPsi(project, file);
                }
            };
        }

        protected void actionPerformedImpl(
            AnActionEvent e,
            Project project,
            String title,
            JBIterable<? extends VirtualFile> files
        ) {
            ScratchFileService fileService = ScratchFileService.getInstance();
            PerFileMappings<Language> mapping = fileService.getScratchesMapping();
            LRUPopupBuilder.forFileLanguages(project, title, files, mapping).showInBestPositionFor(e.getDataContext());
        }
    }
}