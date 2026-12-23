// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.refactoring.introduce;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.document.util.TextRange;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.unwrap.ScopeHighlighter;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Pair;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

public final class IntroduceTargetChooser {
    private static final int MAX_TEXT_LENGTH = 100;

    private IntroduceTargetChooser() {
    }

    public static <T extends PsiElement>
    void showChooser(Editor editor, List<? extends T> expressions, Consumer<? super T> callback, Function<? super T, String> renderer) {
        showChooser(editor, expressions, callback, renderer, RefactoringLocalize.introduceTargetChooserExpressionsTitle());
    }

    public static <T extends PsiElement> void showChooser(
        Editor editor,
        List<? extends T> expressions,
        Consumer<? super T> callback,
        Function<? super T, String> renderer,
        LocalizeValue title
    ) {
        showChooser(editor, expressions, callback, renderer, title, ScopeHighlighter.NATURAL_RANGER);
    }

    public static <T extends PsiElement> void showChooser(
        Editor editor,
        List<? extends T> expressions,
        Consumer<? super T> callback,
        Function<? super T, String> renderer,
        LocalizeValue title,
        Function<? super PsiElement, ? extends TextRange> ranger
    ) {
        showChooser(editor, expressions, callback, renderer, title, -1, ranger);
    }

    public static <T extends PsiElement> void showChooser(
        Editor editor,
        List<? extends T> expressions,
        Consumer<? super T> callback,
        Function<? super T, String> renderer,
        LocalizeValue title,
        int selection,
        Function<? super PsiElement, ? extends TextRange> ranger
    ) {
        ReadAction.nonBlocking(() -> ContainerUtil.map(expressions, t -> new MyIntroduceTarget<>(t, ranger.apply(t), renderer.apply(t))))
            .finishOnUiThread(
                Application::getNoneModalityState,
                targets ->
                    showIntroduceTargetChooser(editor, targets, target -> callback.accept(target.getPlace()), title, selection)
            )
            .expireWhen(editor::isDisposed)
            .submit(AppExecutorUtil.getAppExecutorService());
    }

    /**
     * Shows the targets in a list popup over the editor; the selected target is highlighted in the editor. The callback gets the
     * chosen target after the popup closed, and only while the target is still valid. Nothing is called when the popup is cancelled.
     *
     * @param selection the index of the target selected at the start, {@code -1} for the first one
     */
    @RequiredUIAccess
    public static <T extends IntroduceTarget> void showIntroduceTargetChooser(
        Editor editor,
        List<? extends T> expressions,
        Consumer<? super T> callback,
        LocalizeValue title,
        int selection
    ) {
        AtomicReference<ScopeHighlighter> highlighter = new AtomicReference<>(new ScopeHighlighter(editor));

        BaseListPopupStep<T> step = new BaseListPopupStep<T>(title.get(), expressions) {
            @Override
            @RequiredReadAction
            public String getTextFor(T value) {
                return trimText(value.render());
            }

            @Override
            public PopupStep onChosen(T selectedValue, boolean finalChoice) {
                return doFinalStep(() -> {
                    if (selectedValue.isValid()) {
                        callback.accept(selectedValue);
                    }
                });
            }
        };
        int defaultIndex = selection > -1 ? selection : 0;
        step.setDefaultOptionIndex(defaultIndex);

        Consumer<Object> highlight = value -> {
            ScopeHighlighter h = highlighter.get();
            if (h == null) {
                return;
            }
            h.dropHighlight();
            if (value instanceof IntroduceTarget target && target.isValid()) {
                TextRange range = target.getTextRange();
                h.highlight(Pair.create(range, Collections.singletonList(range)));
            }
        };
        ListPopup popup = JBPopupFactory.getInstance().createListPopup(step);
        popup.setRequestFocus(true);
        popup.addSelectionListener(highlight::accept);
        // a frontend may select the default target before the listener is added: highlight it here as well
        if (defaultIndex < expressions.size()) {
            highlight.accept(expressions.get(defaultIndex));
        }
        popup.addListener(new JBPopupListener() {
            @Override
            public void onClosed(LightweightWindowEvent event) {
                ScopeHighlighter h = highlighter.getAndSet(null);
                if (h != null) {
                    h.dropHighlight();
                }
            }
        });

        EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
        Project project = editor.getProject();
        if (project != null && !popup.isDisposed()) {
            PopupNavigationUtil.hidePopupIfDumbModeStarts(popup, project);
        }
    }

    private static String trimText(String text) {
        int firstNewLinePos = text.indexOf('\n');
        String trimmedText = text.substring(0, firstNewLinePos != -1 ? firstNewLinePos : Math.min(MAX_TEXT_LENGTH, text.length()));
        if (trimmedText.length() != text.length()) {
            trimmedText += " ...";
        }
        return trimmedText;
    }

    private static final class MyIntroduceTarget<T extends PsiElement> extends PsiIntroduceTarget<T> {
        private final TextRange myTextRange;
        private final String myText;

        MyIntroduceTarget(T psi, TextRange range, String text) {
            super(psi);
            myTextRange = range;
            myText = text;
        }

        @Override
        @RequiredReadAction
        public TextRange getTextRange() {
            return myTextRange;
        }

        @Override
        @RequiredReadAction
        public String render() {
            return myText;
        }

        @Override
        public String toString() {
            return myText;
        }
    }
}
