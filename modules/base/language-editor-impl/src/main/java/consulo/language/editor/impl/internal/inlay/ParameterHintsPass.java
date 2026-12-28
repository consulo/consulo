// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.inlay;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.application.internal.ProgressIndicatorBase;
import consulo.application.progress.ProgressIndicator;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKind;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.impl.EditorScrollingPositionKeeper;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.editor.highlight.HighlightingLevelManager;
import consulo.language.editor.impl.highlight.EditorBoundHighlightingPass;
import consulo.language.editor.inlay.HintInfoFilter;
import consulo.language.editor.internal.inlay.HintUtils;
import consulo.language.editor.inlay.MethodInfoExcludeListFilter;
import consulo.language.editor.inlay.*;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.AsyncPromise;
import consulo.util.concurrent.CancellablePromise;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static consulo.language.editor.impl.internal.inlay.ParameterHintsPassFactory.forceHintsUpdateOnNextPass;

// TODO This pass should be rewritten with new API
public final class ParameterHintsPass extends EditorBoundHighlightingPass {
    private final Int2ObjectMap<List<HintData>> myHints = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectMap<String> myShowOnlyIfExistedBeforeHints = new Int2ObjectOpenHashMap<>();
    private final PsiElement myRootElement;
    private final HintInfoFilter myHintInfoFilter;
    private final boolean myForceImmediateUpdate;
    private final boolean myPreview;

    public ParameterHintsPass(PsiElement element, Editor editor, HintInfoFilter hintsFilter, boolean forceImmediateUpdate) {
        this(element, editor, hintsFilter, forceImmediateUpdate, false);
    }

    private ParameterHintsPass(
        PsiElement element,
        Editor editor,
        HintInfoFilter hintsFilter,
        boolean forceImmediateUpdate,
        boolean preview
    ) {
        super(editor, element.getContainingFile(), true);
        myRootElement = element;
        myHintInfoFilter = hintsFilter;
        myForceImmediateUpdate = forceImmediateUpdate;
        myPreview = preview;
    }

    /**
     * @return the pass which collects the hints whether they are enabled in the settings or not
     */
    public static ParameterHintsPass forPreview(PsiFile file, Editor editor) {
        return new ParameterHintsPass(file, editor, hint -> true, true, true);
    }

    /**
     * Updates inlays recursively for a given element.
     * Use {@link NonBlockingReadActionImpl#waitForAsyncTaskCompletion() } in tests to wait for the results.
     * <p>
     * Return promise in EDT.
     */
    @RequiredReadAction
    public static CancellablePromise<?> asyncUpdate(PsiElement element, Editor editor) {
        MethodInfoExcludeListFilter filter = MethodInfoExcludeListFilter.forLanguage(element.getLanguage());
        AsyncPromise<Object> promise = new AsyncPromise<>();
        SmartPsiElementPointer<PsiElement> elementPtr = SmartPointerManager.getInstance(element.getProject())
            .createSmartPsiElementPointer(element);
        ReadAction.nonBlocking(() -> collectInlaysInPass(editor, filter, elementPtr))
            .finishOnUiThread(Application::getAnyModalityState, pass -> {
                if (pass != null) {
                    pass.applyInformationToEditor();
                }
                promise.setResult(null);
            })
            .submit(AppExecutorUtil.getAppExecutorService());
        return promise;
    }

    @RequiredReadAction
    private static ParameterHintsPass collectInlaysInPass(
        Editor editor,
        MethodInfoExcludeListFilter filter,
        SmartPsiElementPointer<PsiElement> elementPtr
    ) {
        PsiElement element = elementPtr.getElement();
        if (element == null || editor.isDisposed()) {
            return null;
        }
        try {
            ParameterHintsPass pass = new ParameterHintsPass(element, editor, filter, true);
            pass.doCollectInformation(new ProgressIndicatorBase());
            return pass;
        }
        catch (IndexNotReadyException e) {
            return null;
        }
    }

    @Override
    @RequiredReadAction
    public void doCollectInformation(ProgressIndicator progress) {
        myHints.clear();

        Language language = myFile.getLanguage();
        InlayParameterHintsProvider provider = InlayParameterHintsProvider.forLanguage(language);
        if (provider == null) {
            return;
        }

        if (!myPreview) {
            if (!provider.canShowHintsWhenDisabled() && !isEnabled(language) || myEditor.getEditorKind() == EditorKind.DIFF) {
                return;
            }

            if (!HighlightingLevelManager.getInstance(myFile.getProject()).shouldHighlight(myFile)) {
                return;
            }
        }

        provider.createTraversal(myRootElement).forEach(element -> process(element, provider));
    }

    private static boolean isEnabled(Language language) {
        return HintUtils.isParameterHintsEnabledForLanguage(language);
    }

    private void process(PsiElement element, InlayParameterHintsProvider provider) {
        List<InlayInfo> hints = provider.getParameterHints(element, myFile);
        if (hints.isEmpty()) {
            return;
        }
        HintInfo info = provider.getHintInfo(element, myFile);

        boolean showHints = info == null || info instanceof HintInfo.OptionInfo || myHintInfoFilter.showHint(info);

        Stream<InlayInfo> inlays = hints.stream();
        if (!showHints) {
            inlays = inlays.filter(inlayInfo -> !inlayInfo.isFilterByExcludeList());
        }

        inlays.forEach(hint -> {
            int offset = hint.getOffset();
            if (!canShowHintsAtOffset(offset)) {
                return;
            }
            if (ParameterNameHintsSuppressor.isSuppressedForImpl(myFile, hint)) {
                return;
            }

            String presentation = provider.getInlayPresentation(hint.getText());
            if (hint.isShowOnlyIfExistedBefore()) {
                myShowOnlyIfExistedBeforeHints.put(offset, presentation);
            }
            else {
                List<HintData> hintList = myHints.get(offset);
                if (hintList == null) {
                    myHints.put(offset, hintList = new ArrayList<>());
                }
                HintWidthAdjustment widthAdjustment = convertHintPresentation(hint.getWidthAdjustment(), provider);
                hintList.add(new HintData(presentation, hint.isRelatesToPrecedingText(), widthAdjustment));
            }
        });
    }

    private static HintWidthAdjustment convertHintPresentation(
        HintWidthAdjustment widthAdjustment,
        InlayParameterHintsProvider provider
    ) {
        if (widthAdjustment != null) {
            String hintText = widthAdjustment.getHintTextToMatch();
            if (hintText != null) {
                String adjusterHintPresentation = provider.getInlayPresentation(hintText);
                if (!hintText.equals(adjusterHintPresentation)) {
                    widthAdjustment = new HintWidthAdjustment(
                        widthAdjustment.getEditorTextToMatch(),
                        adjusterHintPresentation,
                        widthAdjustment.getAdjustmentPosition()
                    );
                }
            }
        }
        return widthAdjustment;
    }

    @Override
    @RequiredUIAccess
    public void doApplyInformationToEditor() {
        EditorScrollingPositionKeeper.perform(myEditor, false, () -> {
            ParameterHintsPresentationManager manager = ParameterHintsPresentationManager.getInstance();
            List<Inlay<?>> hints = hintsInRootElementArea(manager);
            ParameterHintsUpdater updater = new ParameterHintsUpdater(
                myEditor,
                hints,
                myHints,
                myShowOnlyIfExistedBeforeHints,
                myForceImmediateUpdate
            );
            updater.update();
        });

        if (ParameterHintsUpdater.hintRemovalDelayed(myEditor)) {
            forceHintsUpdateOnNextPass(myEditor);
        }
        else if (myRootElement == myFile) {
            ParameterHintsPassFactory.putCurrentPsiModificationStamp(myEditor, myFile);
        }
    }

    @RequiredReadAction
    private List<Inlay<?>> hintsInRootElementArea(ParameterHintsPresentationManager manager) {
        TextRange range = myRootElement.getTextRange();
        int elementStart = range.getStartOffset();
        int elementEnd = range.getEndOffset();

        // Adding hints on the borders is allowed only in case root element is a document
        // See: canShowHintsAtOffset
        if (myDocument.getTextLength() != range.getLength()) {
            ++elementStart;
            --elementEnd;
        }

        return manager.getParameterHintsInRange(myEditor, elementStart, elementEnd);
    }

    /**
     * Adding hints on the borders of root element (at startOffset or endOffset)
     * is allowed only in the case when root element is a document
     *
     * @return true if a given offset can be used for hint rendering
     */
    @RequiredReadAction
    private boolean canShowHintsAtOffset(int offset) {
        TextRange rootRange = myRootElement.getTextRange();

        if (!rootRange.containsOffset(offset)) {
            return false;
        }
        if (offset > rootRange.getStartOffset() && offset < rootRange.getEndOffset()) {
            return true;
        }

        return myDocument.getTextLength() == rootRange.getLength();
    }

    static final class HintData {
        final String presentationText;
        final boolean relatesToPrecedingText;
        final HintWidthAdjustment widthAdjustment;

        HintData(String text, boolean relatesToPrecedingText, HintWidthAdjustment widthAdjustment) {
            presentationText = text;
            this.relatesToPrecedingText = relatesToPrecedingText;
            this.widthAdjustment = widthAdjustment;
        }

        @Override
        public String toString() {
            return '\'' + presentationText + '\'';
        }
    }
}