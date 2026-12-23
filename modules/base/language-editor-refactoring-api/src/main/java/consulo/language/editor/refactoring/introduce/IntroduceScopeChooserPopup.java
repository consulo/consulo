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
package consulo.language.editor.refactoring.introduce;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorColors;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.codeEditor.markup.MarkupModel;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.util.TextRange;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ListBox;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.KeyPressedEvent;
import consulo.ui.event.details.KeyCode;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The popup an introduce refactoring shows when the selection sits in several nested scopes (methods, closures): the
 * scopes, innermost first, with a check box under them ("refactor super method"). The selected scope is highlighted in
 * the editor; Enter or a double click picks it.
 */
public final class IntroduceScopeChooserPopup<T> {
    private final Editor myEditor;
    private final List<T> myScopes;

    private LocalizeValue myTitle = LocalizeValue.empty();
    private BiConsumer<T, TextItemPresentation> myRenderer = (scope, presentation) -> presentation.append(String.valueOf(scope));
    private Function<T, @Nullable TextRange> myHighlightRange = scope -> null;
    private @Nullable Function<T, LocalizeValue> myCheckBoxText;
    private Predicate<T> myCheckBoxEnabled = scope -> true;

    private IntroduceScopeChooserPopup(Editor editor, List<? extends T> scopes) {
        if (scopes.isEmpty()) {
            throw new IllegalArgumentException("No scopes to choose from");
        }
        myEditor = editor;
        myScopes = new ArrayList<>(scopes);
    }

    public static <T> IntroduceScopeChooserPopup<T> create(Editor editor, List<? extends T> scopes) {
        return new IntroduceScopeChooserPopup<>(editor, scopes);
    }

    public IntroduceScopeChooserPopup<T> title(LocalizeValue title) {
        myTitle = title;
        return this;
    }

    public IntroduceScopeChooserPopup<T> renderer(BiConsumer<T, TextItemPresentation> renderer) {
        myRenderer = renderer;
        return this;
    }

    /**
     * The range highlighted in the editor while the scope is selected - none when the function gives {@code null}.
     */
    public IntroduceScopeChooserPopup<T> highlightRange(Function<T, @Nullable TextRange> highlightRange) {
        myHighlightRange = highlightRange;
        return this;
    }

    /**
     * A check box under the scopes, checked at the start; its text and whether it can be changed follow the selected scope.
     */
    public IntroduceScopeChooserPopup<T> checkBox(Function<T, LocalizeValue> text, Predicate<T> enabled) {
        myCheckBoxText = text;
        myCheckBoxEnabled = enabled;
        return this;
    }

    /**
     * Shows the popup in the editor. The callback gets the chosen scope and whether the check box was checked (and
     * enabled); it runs after the popup closed. Nothing is called when the popup is cancelled.
     */
    @RequiredUIAccess
    public JBPopup show(BiConsumer<T, Boolean> chosen) {
        UIAccess uiAccess = UIAccess.current();

        ListBox<T> list = ListBox.create(myScopes);
        list.setRenderer((presentation, item) -> {
            T scope = item.getValue();
            if (scope != null) {
                myRenderer.accept(scope, presentation);
            }
        });

        Function<T, LocalizeValue> checkBoxText = myCheckBoxText;
        CheckBox checkBox = checkBoxText == null ? null : CheckBox.create(LocalizeValue.empty(), true);

        List<RangeHighlighter> highlighters = new ArrayList<>();
        Consumer<T> update = scope -> {
            dropHighlighters(highlighters);
            TextRange range = myHighlightRange.apply(scope);
            if (range != null) {
                MarkupModel markupModel = myEditor.getMarkupModel();
                highlighters.add(markupModel.addRangeHighlighter(
                    EditorColors.SEARCH_RESULT_ATTRIBUTES,
                    range.getStartOffset(),
                    range.getEndOffset(),
                    HighlighterLayer.SELECTION - 1,
                    HighlighterTargetArea.EXACT_RANGE
                ));
            }
            if (checkBox != null && checkBoxText != null) {
                checkBox.setLabelText(checkBoxText.apply(scope));
                checkBox.setEnabled(myCheckBoxEnabled.test(scope));
            }
        };

        T first = myScopes.get(0);
        list.setValue(first);
        update.accept(first);
        list.addValueListener(event -> {
            T scope = event.getValue();
            if (scope != null) {
                update.accept(scope);
            }
        });

        DockLayout content = DockLayout.create();
        content.center(ScrollableLayout.create(list));
        if (checkBox != null) {
            content.bottom(checkBox);
        }

        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(content, list)
            .setTitle(myTitle)
            .setMovable(false)
            .setResizable(false)
            .setRequestFocus(true)
            .addListener(new JBPopupListener() {
                @Override
                public void onClosed(LightweightWindowEvent event) {
                    dropHighlighters(highlighters);
                }
            })
            .createPopup();

        Runnable choose = () -> {
            T scope = list.getValue();
            if (scope == null || popup.isDisposed()) {
                return;
            }
            boolean checked = checkBox != null && checkBox.isEnabled() && checkBox.getValueOrError();
            popup.cancel();
            // after the popup is gone, so that what comes next (a dialog, an in-place refactoring) gets the focus
            uiAccess.give(() -> chosen.accept(scope, checked));
        };
        list.addDoubleClickListener(event -> choose.run());
        onEnter(list, choose);
        if (checkBox != null) {
            onEnter(checkBox, choose);
        }

        myEditor.showPopupInBestPositionFor(popup);
        return popup;
    }

    private static void onEnter(Component component, Runnable action) {
        component.addKeyPressedListener((KeyPressedEvent event) -> {
            if (event.getInputDetails().getKeyCode() == KeyCode.ENTER) {
                action.run();
            }
        });
    }

    private static void dropHighlighters(List<RangeHighlighter> highlighters) {
        for (RangeHighlighter highlighter : highlighters) {
            highlighter.dispose();
        }
        highlighters.clear();
    }
}
