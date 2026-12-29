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
package consulo.language.codeStyle.impl.internal.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.impl.internal.CodeFormatterFacade;
import consulo.language.codeStyle.internal.CodeStyleInternalKeys;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorBoxStyle;
import consulo.language.file.light.LightVirtualFile;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.language.version.LanguageVersion;
import consulo.language.version.LanguageVersionUtil;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.ModalityState;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The sample of a page, formatted with the values the user has chosen so far.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class CodeStylePreview implements Disposable {
    private static final int UPDATE_DELAY = 200;

    private final Project myProject;
    private final CodeStylePage myPage;
    private final FileType myFileType;
    private final EditorBox myEditorBox;
    private final DockLayout myLayout;

    private @Nullable CodeStyleValues myShownValues;
    private @Nullable Future<?> myScheduled;
    private @Nullable Disposable myFormatting;

    @RequiredUIAccess
    CodeStylePreview(Project project, CodeStylePage page, FileType fileType, Disposable parentDisposable) {
        myProject = project;
        myPage = page;
        myFileType = fileType;
        myEditorBox = project.getApplication().getInstance(EditorBoxBuilderFactory.class)
            .create(project)
            .fileType(fileType)
            .text(page.getSample().get())
            .multiline()
            .editorFont()
            .viewer()
            .customize(this::customize)
            .build();
        myEditorBox.addStyle(EditorBoxStyle.INPLACE);

        // the splitter and the tabs already draw a line on the other two sides
        myLayout = DockLayout.create(Space.NONE).center(myEditorBox);
        myLayout.borderBuilder().rightSet().bottomSet().apply();
        Disposer.register(parentDisposable, this);
    }

    Component getComponent() {
        return myLayout;
    }

    /**
     * Formats the sample a moment later, the last call counts.
     */
    @RequiredUIAccess
    void update(CodeStyleValues values) {
        cancel();

        UIAccess uiAccess = UIAccess.current();
        myScheduled = uiAccess.getScheduler().schedule(() -> format(values), ModalityState.any(), UPDATE_DELAY, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void format(CodeStyleValues values) {
        // the user goes on changing the values meanwhile
        CodeStyleSettings settings = values.getSettings().clone();
        Language language = values.getLanguage();
        CodeStyleValues ownValues = settings.getValues(language);
        if (myPage.getSampleRightMargin() > 0) {
            ownValues.set(StandardCodeStyle.RIGHT_MARGIN, myPage.getSampleRightMargin());
        }
        String sample = myPage.getSample().get();

        Disposable formatting = Disposable.newDisposable("CodeStylePreview");
        Disposer.register(this, formatting);
        myFormatting = formatting;

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            formatting,
            () -> Coroutine
                .first(ReadLock.<Object, String>apply(ignored -> format(myProject, myFileType, sample, settings, language)))
                .then(UIAction.<String, String>apply(text -> {
                    if (myFormatting == formatting) {
                        myFormatting = null;
                        show(text, ownValues);
                        Disposer.dispose(formatting);
                    }
                    return text;
                }))
        );
    }

    @RequiredReadAction
    public static String format(Project project, FileType fileType, String sample, CodeStyleSettings settings, Language language) {
        CodeStyleDescription description = settings.getValues(language).getDescription();
        PsiFile file = createFile(project, fileType, sample, settings, language);
        description.getSamplePreparation().accept(file);
        String formatted = new CodeFormatterFacade(settings, language).formatDetached(file);
        return description.getSampleCompletion().apply(createFile(project, fileType, formatted, settings, language), settings);
    }

    @RequiredReadAction
    private static PsiFile createFile(Project project, FileType fileType, String text, CodeStyleSettings settings, Language language) {
        String name = "sample." + fileType.getDefaultExtension();
        // the version of the language may depend on the type of the file
        LightVirtualFile virtualFile = new LightVirtualFile(name, fileType, text);
        LanguageVersion version = LanguageVersionUtil.findLanguageVersion(language, project, virtualFile);
        PsiFile file = Objects.requireNonNull(
            PsiFileFactory.getInstance(project).createFileFromText(name, version, text, false, true, false)
        );
        // what is asked for the settings of the file while it is formatted gets these too
        file.putUserData(CodeStyleInternalKeys.OWN_SETTINGS, settings);
        return file;
    }

    /**
     * The box makes a new editor every time the page is opened again.
     */
    private void customize(Editor editor) {
        CodeStyleValues values = myShownValues;
        if (values != null) {
            editor.getSettings().setTabSize(values.get(StandardCodeStyle.TAB_SIZE));
            editor.getSettings().setUseTabCharacter(values.get(StandardCodeStyle.USE_TAB_CHARACTER));
            editor.getSettings().setRightMargin(values.get(StandardCodeStyle.RIGHT_MARGIN));
            editor.getSettings().setRightMarginShown(true);
        }
    }

    @RequiredUIAccess
    private void show(String text, CodeStyleValues values) {
        myShownValues = values;
        Editor editor = myEditorBox.getEditor();
        if (editor != null) {
            customize(editor);
        }
        if (text.equals(myEditorBox.getValue())) {
            return;
        }

        int scrollOffset = editor == null ? 0 : editor.getScrollingModel().getVerticalScrollOffset();
        myEditorBox.setValue(text);
        if (editor != null) {
            // a new text leaves the caret at its end, and the editor follows it
            editor.getCaretModel().moveToOffset(0);
            editor.getScrollingModel().scrollVertically(scrollOffset);
        }
    }

    private void cancel() {
        Future<?> scheduled = myScheduled;
        if (scheduled != null) {
            myScheduled = null;
            scheduled.cancel(false);
        }
        Disposable formatting = myFormatting;
        if (formatting != null) {
            myFormatting = null;
            Disposer.dispose(formatting);
        }
    }

    @Override
    public void dispose() {
        cancel();
    }
}
