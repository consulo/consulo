/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
/*
 * Copyright 2013-2027 consulo.io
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
package consulo.usage.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.EditorPopupTracker;
import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.ScrollType;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.TextAttributes;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.find.FindManager;
import consulo.find.FindModel;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.language.psi.PsiNamedElement;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.Label;
import consulo.ui.LightPopup;
import consulo.ui.Point2D;
import consulo.ui.PopupOptions;
import consulo.ui.RelativePoint2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.font.Font;
import consulo.ui.layout.DockLayout;
import consulo.usage.UsageContextPanelBase;
import consulo.usage.UsageInfo;
import consulo.usage.UsagePreviewPanel;
import consulo.usage.UsageViewPresentation;
import consulo.usage.localize.UsageLocalize;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

public class UsagePreviewPanelImpl extends UsageContextPanelBase implements UsagePreviewPanel, UiDataProvider {
    private static final Key<Boolean> IN_PREVIEW_USAGE_FLAG = Key.create("IN_PREVIEW_USAGE_FLAG");

    private final boolean myIsEditor;
    private @Nullable Editor myEditor;
    private @Nullable LightPopup myReplacementPopup;
    private @Nullable List<? extends UsageInfo> myCachedSelectedUsageInfos;
    private @Nullable Pattern myCachedSearchPattern;
    private @Nullable Pattern myCachedReplacePattern;

    @RequiredUIAccess
    public UsagePreviewPanelImpl(Project project, UsageViewPresentation presentation, boolean isEditor) {
        super(project, presentation);
        myIsEditor = isEditor;
        getUIComponent().putUserData(UiDataProvider.KEY, this);
    }

    @Override
    public void uiDataSnapshot(DataSink sink) {
        Editor editor = myEditor;
        if (editor == null) {
            return;
        }
        sink.set(Editor.KEY, editor);
        if (Registry.is("ide.find.preview.navigate.to.caret")) {
            LogicalPosition position = editor.getCaretModel().getLogicalPosition();
            sink.lazy(Navigatable.KEY_OF_ARRAY, () -> {
                VirtualFile file = FileDocumentManager.getInstance().getFile(editor.getDocument());
                return file == null ? null : new Navigatable[]{
                    OpenFileDescriptorFactory.getInstance(myProject).newBuilder(file).line(position.line).column(position.column).build()
                };
            });
        }
    }

    /**
     * @return 0 while there is no code to show
     */
    public int getLineHeight() {
        Editor editor = myEditor;
        return editor == null ? 0 : editor.getLineHeight();
    }

    @Override
    @RequiredUIAccess
    protected void updateLayoutLater(@Nullable List<? extends UsageInfo> infos) {
        LocalizeValue cannotPreviewMessage = getCannotPreviewMessage(infos);
        if (infos == null || cannotPreviewMessage.isNotEmpty()) {
            showEmptyText(cannotPreviewMessage);
            releaseEditor();
        }
        else {
            resetEditor(infos);
        }
    }

    @Override
    public LocalizeValue getCannotPreviewMessage(@Nullable List<? extends UsageInfo> infos) {
        if (infos == null || infos.isEmpty()) {
            return UsageLocalize.selectTheUsageToPreview();
        }
        PsiFile psiFile = null;
        for (UsageInfo info : infos) {
            PsiElement element = info.getElement();
            if (element == null) {
                continue;
            }
            PsiFile file = element.getContainingFile();
            if (psiFile == null) {
                psiFile = file;
            }
            else if (psiFile != file) {
                return UsageLocalize.severalOccurrencesSelected();
            }
        }
        return LocalizeValue.empty();
    }

    @RequiredUIAccess
    private void resetEditor(List<? extends UsageInfo> infos) {
        PsiElement psiElement = infos.get(0).getElement();
        if (psiElement == null) {
            return;
        }
        PsiFile psiFile = psiElement.getContainingFile();
        if (psiFile == null) {
            return;
        }

        PsiLanguageInjectionHost host = InjectedLanguageManager.getInstance(myProject).getInjectionHost(psiFile);
        if (host != null) {
            psiFile = host.getContainingFile();
            if (psiFile == null) {
                return;
            }
        }

        Document document = PsiDocumentManager.getInstance(psiFile.getProject()).getDocument(psiFile);
        if (document == null) {
            return;
        }

        Editor editor = myEditor;
        if (editor == null || document != editor.getDocument()) {
            editor = createEditor(psiFile, document);
            showContent(editor.getUIComponent());
            releaseEditor();
            myEditor = editor;
        }

        Pattern searchPattern = myPresentation.getSearchPattern();
        Pattern replacePattern = myPresentation.getReplacePattern();
        if (!Objects.equals(infos, myCachedSelectedUsageInfos)
            // avoid moving viewport
            || !UsageViewPresentation.arePatternsEqual(myCachedSearchPattern, searchPattern)
            || !UsageViewPresentation.arePatternsEqual(myCachedReplacePattern, replacePattern)) {
            highlight(infos, editor);
            myCachedSelectedUsageInfos = infos;
            myCachedSearchPattern = searchPattern;
            myCachedReplacePattern = replacePattern;
        }
    }

    @RequiredUIAccess
    private void highlight(List<? extends UsageInfo> infos, Editor editor) {
        MarkupModel markupModel = editor.getMarkupModel();
        for (RangeHighlighter highlighter : markupModel.getAllHighlighters()) {
            if (highlighter.getUserData(IN_PREVIEW_USAGE_FLAG) != null) {
                highlighter.dispose();
            }
        }
        closeReplacementPopup();

        TextAttributes attributes =
            EditorColorsManager.getInstance().getGlobalScheme().getAttributes(EditorColors.SEARCH_RESULT_ATTRIBUTES);
        FindModel findModel = getReplacementModel();
        for (int i = infos.size() - 1; i >= 0; i--) { // finish with the first usage so that caret end up there
            UsageInfo info = infos.get(i);
            PsiElement psiElement = info.getElement();
            if (psiElement == null || !psiElement.isValid()) {
                continue;
            }

            TextRange infoRange = info.getRangeInElement();
            TextRange textRange = getHighlightedRange(psiElement, infoRange);

            addHighlighter(markupModel, textRange, attributes);
            if (infoRange != null && findModel != null) {
                addHighlighter(
                    markupModel,
                    infoRange,
                    new TextAttributes(
                        null,
                        null,
                        editor.getColorsScheme().getColor(EditorColors.CARET_COLOR),
                        EffectType.BOXED,
                        Font.PLAIN
                    )
                );
                editor.getCaretModel().moveToOffset(infoRange.getEndOffset());
            }
            else {
                editor.getCaretModel().moveToOffset(textRange.getEndOffset());
            }

            if (findModel != null && infos.size() == 1 && infoRange != null && infoRange.equals(textRange)) {
                showReplacementPopup(editor, infoRange, findModel);
            }
        }
        editor.getScrollingModel().scrollToCaret(ScrollType.CENTER);
    }

    @RequiredReadAction
    private TextRange getHighlightedRange(PsiElement psiElement, @Nullable TextRange infoRange) {
        TextRange elementRange = psiElement.getTextRange();
        TextRange textRange = infoRange == null
            || infoRange.getStartOffset() > elementRange.getLength()
            || infoRange.getEndOffset() > elementRange.getLength() ? elementRange : elementRange.cutOut(infoRange);
        // hack to determine element range to highlight
        if (psiElement instanceof PsiNamedElement && !(psiElement instanceof PsiFile)) {
            PsiElement nameElement = psiElement.getContainingFile().findElementAt(psiElement.getTextOffset());
            if (nameElement != null) {
                textRange = nameElement.getTextRange();
            }
        }
        // highlight injected element in host document text range
        return InjectedLanguageManager.getInstance(myProject).injectedToHost(psiElement, textRange);
    }

    private static void addHighlighter(MarkupModel markupModel, TextRange range, TextAttributes attributes) {
        RangeHighlighter highlighter = markupModel.addRangeHighlighter(
            range.getStartOffset(),
            range.getEndOffset(),
            HighlighterLayer.ADDITIONAL_SYNTAX,
            attributes,
            HighlighterTargetArea.EXACT_RANGE
        );
        highlighter.putUserData(IN_PREVIEW_USAGE_FLAG, Boolean.TRUE);
    }

    // region what a usage is replaced with

    /**
     * @return null if nothing is replaced
     */
    private @Nullable FindModel getReplacementModel() {
        Pattern searchPattern = myPresentation.getSearchPattern();
        Pattern replacePattern = myPresentation.getReplacePattern();
        if (searchPattern == null || replacePattern == null) {
            return null;
        }
        FindModel stub = new FindModel();
        stub.setMultiline(true);
        stub.setRegularExpressions(true);
        stub.setReplaceAll(true);
        stub.setReplaceState(true);
        stub.setStringToFind(searchPattern.pattern());
        stub.setStringToReplace(replacePattern.pattern());
        return stub;
    }

    @RequiredUIAccess
    private void showReplacementPopup(Editor editor, TextRange range, FindModel findModel) {
        String replacement;
        try {
            Document document = editor.getDocument();
            replacement = FindManager.getInstance(myProject)
                .getStringToReplace(document.getText(range), findModel, range.getStartOffset(), document.getText());
        }
        catch (FindManager.MalformedReplacementStringException e) {
            //Not a problem, just don't show balloon in this case
            return;
        }
        if (replacement == null
            || !Registry.is("ide.find.show.replacement.hint.for.simple.regexp") && replacement.equals(findModel.getStringToReplace())) {
            return;
        }

        LightPopup popup = LightPopup.create(
            PopupOptions.builder().disableRequestFocus().disableCancelOnClickOutside().disableCancelOnEscape().closeButton().build()
        );
        // the text is code, an underscore in it is not a mnemonic
        Label label = Label.create(LocalizeValue.of(StringUtil.escapeMnemonics(replacement)));
        popup.setContent(DockLayout.create().center(label));
        myReplacementPopup = popup;
        EditorPopupTracker.show(editor, popup, editor.getLineHeight(), () -> {
            if (range.getEndOffset() > editor.getDocument().getTextLength()) {
                return null;
            }
            CaretPixelLocation location =
                editor instanceof CaretPixelLocationProvider provider ? provider.getOffsetPixelLocation(range.getStartOffset()) : null;
            return location == null ? null : RelativePoint2D.of(editor.getContentUIComponent(), new Point2D(location.x(), location.y()));
        });
    }

    @RequiredUIAccess
    private void closeReplacementPopup() {
        LightPopup popup = myReplacementPopup;
        if (popup != null) {
            myReplacementPopup = null;
            popup.close();
        }
    }

    // endregion

    private Editor createEditor(PsiFile psiFile, Document document) {
        Editor editor = EditorFactory.getInstance()
            .createEditor(document, myProject, psiFile.getVirtualFile(), !myIsEditor, EditorKind.PREVIEW);

        EditorSettings settings = editor.getSettings();
        settings.setLineMarkerAreaShown(myIsEditor);
        settings.setFoldingOutlineShown(false);
        settings.setAdditionalColumnsCount(0);
        settings.setAdditionalLinesCount(0);
        settings.setAnimatedScrolling(false);
        settings.setAutoCodeFoldingEnabled(false);
        return editor;
    }

    @RequiredUIAccess
    private void releaseEditor() {
        closeReplacementPopup();
        Editor editor = myEditor;
        if (editor != null) {
            EditorFactory.getInstance().releaseEditor(editor);
            myEditor = null;
            myCachedSelectedUsageInfos = null;
            myCachedSearchPattern = null;
            myCachedReplacePattern = null;
        }
    }

    @Override
    public void dispose() {
        super.dispose();
        releaseEditor();
    }
}
