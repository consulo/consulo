// Copyright 2000-2022 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.refactoring.rename.inplace;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.ContentInlayRenderer;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.InlayContentSegment;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.colorScheme.TextAttributesKey;
import consulo.disposer.Disposer;
import consulo.language.editor.completion.lookup.LookupEx;
import consulo.language.editor.completion.lookup.LookupManager;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.rename.RenamePsiElementProcessor;
import consulo.language.editor.refactoring.util.TextOccurrencesUtil;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.psi.PsiNamedElement;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.Hyperlink;
import consulo.ui.ImageBox;
import consulo.ui.Label;
import consulo.ui.LabelStyle;
import consulo.ui.Space;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.image.Image;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.Layout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static consulo.codeEditor.DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_DEFAULT;
import static consulo.codeEditor.DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_FOCUSED;
import static consulo.codeEditor.DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_HOVERED;

/**
 * Buttons an in-place refactoring puts into the editor next to the name being typed - the gear of its options above all.
 * They are inlays given by their content alone ({@link ContentInlayRenderer}), so every frontend draws and clicks them,
 * and the options they show are a {@link Component} in a popup.
 */
public final class TemplateInlayUtil {
    private TemplateInlayUtil() {
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButton(
        Editor editor,
        int offset,
        SelectableInlayPresentation presentation,
        VirtualTemplateElement templateElement
    ) {
        Inlay<ContentInlayRenderer> inlay = createInlayButton(editor, offset, presentation);
        if (inlay != null) {
            DumbAwareAction
                .create(e -> {
                    TemplateState templateState = getTemplateState(editor);
                    if (templateState != null) {
                        templateElement.onSelect(templateState);
                    }
                })
                .registerCustomShortcutSet(
                    KeymapUtil.getActiveKeymapShortcuts(VirtualTemplateElement.SELECT_ACTION_ID),
                    editor.getUIComponent(),
                    inlay
                );
        }
        return inlay;
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButton(
        TemplateState templateState,
        int inEditorOffset,
        ContentInlayRenderer presentation
    ) {
        Inlay<ContentInlayRenderer> inlay = createInlayButton(templateState.getEditor(), inEditorOffset, presentation);
        if (inlay != null) {
            Disposer.register(templateState, inlay);
        }
        return inlay;
    }

    /**
     * A renderer only says what the inlay shows, so the inlay is updated when that changes: here when a selectable
     * presentation is selected or unselected; any other presentation updates the inlay it is given on a click itself.
     */
    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createInlayButton(Editor editor, int offset, ContentInlayRenderer presentation) {
        Inlay<ContentInlayRenderer> inlay = editor.getInlayModel().addInlineElement(offset, true, presentation);
        if (inlay == null) {
            return null;
        }
        if (presentation instanceof SelectableInlayPresentation selectable) {
            selectable.addSelectionListener(isSelected -> {
                if (inlay.isValid()) {
                    inlay.update();
                }
            });
        }
        return inlay;
    }

    public static class SelectableTemplateElement implements VirtualTemplateElement {
        private final SelectableInlayPresentation myPresentation;

        public SelectableTemplateElement(SelectableInlayPresentation presentation) {
            myPresentation = presentation;
        }

        public SelectableInlayPresentation getPresentation() {
            return myPresentation;
        }

        @Override
        @RequiredUIAccess
        public void onSelect(TemplateState templateState) {
            myPresentation.setSelected(true);
            templateState.focusCurrentHighlighter(false);
        }
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButtonWithPopup(
        TemplateState templateState,
        int inEditorOffset,
        SelectableInlayPresentation presentation,
        Component panel,
        boolean isPopupAbove
    ) {
        return createNavigatableButtonWithPopup(
            templateState,
            inEditorOffset,
            presentation,
            panel,
            new SelectableTemplateElement(presentation),
            isPopupAbove
        );
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButtonWithPopup(
        TemplateState templateState,
        int inEditorOffset,
        SelectableInlayPresentation presentation,
        Component panel,
        SelectableTemplateElement templateElement,
        boolean isPopupAbove
    ) {
        return createNavigatableButtonWithPopup(templateState, inEditorOffset, presentation, panel, templateElement, isPopupAbove, () -> {
        });
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButtonWithPopup(
        TemplateState templateState,
        int inEditorOffset,
        SelectableInlayPresentation presentation,
        Component panel,
        SelectableTemplateElement templateElement,
        boolean isPopupAbove,
        Runnable logStatisticsOnHide
    ) {
        Inlay<ContentInlayRenderer> inlay =
            createNavigatableButtonWithPopup(templateState.getEditor(), inEditorOffset, presentation, panel, templateElement, isPopupAbove);
        if (inlay == null) {
            return null;
        }
        Disposer.register(templateState, inlay);
        presentation.addSelectionListener(isSelected -> {
            if (!isSelected) {
                logStatisticsOnHide.run();
            }
        });
        return inlay;
    }

    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButtonWithPopup(
        Editor editor,
        int offset,
        SelectableInlayPresentation presentation,
        Component panel,
        boolean isPopupAbove
    ) {
        return createNavigatableButtonWithPopup(
            editor,
            offset,
            presentation,
            panel,
            new SelectableTemplateElement(presentation),
            isPopupAbove
        );
    }

    /**
     * @param panel        the options, shown in a popup each time the button is selected; the focus goes to the first
     *                     control of them
     * @param isPopupAbove whether the popup goes over the line of the button rather than under it, where the editor
     *                     puts its popups
     */
    @RequiredUIAccess
    public static @Nullable Inlay<ContentInlayRenderer> createNavigatableButtonWithPopup(
        Editor editor,
        int offset,
        SelectableInlayPresentation presentation,
        Component panel,
        SelectableTemplateElement templateElement,
        boolean isPopupAbove
    ) {
        Inlay<ContentInlayRenderer> inlay = createNavigatableButton(editor, offset, presentation, templateElement);
        if (inlay == null) {
            return null;
        }
        SimpleReference<JBPopup> shownPopup = SimpleReference.create();
        presentation.addSelectionListener(isSelected -> {
            if (isSelected) {
                showPopup(editor, inlay, presentation, panel, isPopupAbove, shownPopup);
            }
            TemplateState templateState = getTemplateState(editor);
            if (templateState != null) {
                templateState.focusCurrentHighlighter(!isSelected);
            }
        });
        return inlay;
    }

    @RequiredUIAccess
    private static void showPopup(
        Editor editor,
        Inlay<ContentInlayRenderer> inlay,
        SelectableInlayPresentation presentation,
        Component panel,
        boolean isPopupAbove,
        SimpleReference<JBPopup> shownPopup
    ) {
        // the options are shown once: selecting the button again while they are shown does not show them twice
        JBPopup previous = shownPopup.get();
        if ((previous != null && previous.isVisible()) || !inlay.isValid()) {
            return;
        }

        panel.paddingBuilder().topSet(Space.SMALL).bottomSet(Space.X_SMALL).horizontalSet(Space.MEDIUM).apply();
        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(panel, preferredFocusedComponent(panel))
            .setRequestFocus(true)
            .addListener(new JBPopupListener() {
                @Override
                @RequiredUIAccess
                public void onClosed(LightweightWindowEvent event) {
                    presentation.setSelected(false);
                }
            })
            .createPopup();
        shownPopup.set(popup);

        Disposer.register(inlay, popup);

        DumbAwareAction
            .create(e -> {
                popup.cancel();
                TemplateState templateState = getTemplateState(editor);
                if (templateState != null) {
                    CommandProcessor.getInstance().newCommand().project(editor.getProject()).run(templateState::nextTab);
                }
            })
            .registerCustomShortcutSet(KeymapUtil.getActiveKeymapShortcuts(IdeActions.ACTION_EDITOR_ENTER), panel, popup);

        // the names offered for the variable give way to its options, as they do when the popup takes the focus from the
        // editor - a frontend which keeps the lookup open past that would cover the popup with it
        LookupEx lookup = LookupManager.getActiveLookup(editor);
        if (lookup != null) {
            lookup.hideLookup(true);
        }

        try {
            editor.putUserData(EditorPopupHelper.ANCHOR_POPUP_POSITION, inlay.getVisualPosition());
            if (isPopupAbove) {
                EditorPopupHelper.getInstance().showPopupAboveBestPositionFor(editor, popup);
            }
            else {
                EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
            }
        }
        finally {
            editor.putUserData(EditorPopupHelper.ANCHOR_POPUP_POSITION, null);
        }
    }

    /**
     * The component of the options the focus goes to: the first control of them, in the order they are shown, or the
     * options themselves when they have none.
     */
    @RequiredUIAccess
    private static Component preferredFocusedComponent(Component panel) {
        Component focused = findFirstControl(panel);
        return focused != null ? focused : panel;
    }

    @RequiredUIAccess
    private static @Nullable Component findFirstControl(Component component) {
        if (!component.isVisible() || !component.isEnabled()) {
            return null;
        }
        if (component instanceof ValueComponent<?> && component instanceof HasFocus hasFocus && hasFocus.isFocusable()) {
            return component;
        }
        if (component instanceof Layout<?> layout) {
            SimpleReference<Component> found = SimpleReference.create();
            layout.forEachChild(child -> {
                if (found.isNull()) {
                    found.set(findFirstControl(child));
                }
            });
            return found.get();
        }
        return null;
    }

    @RequiredUIAccess
    public static SelectableInlayPresentation createSettingsPresentation(Editor editor) {
        return createSettingsPresentation(editor, event -> {
        });
    }

    @RequiredUIAccess
    public static SelectableInlayPresentation createSettingsPresentation(Editor editor, Consumer<EditorMouseEvent> onClick) {
        LocalizeValue tooltip = LocalizeValue.empty();
        Shortcut shortcut = KeymapUtil.getPrimaryShortcut(VirtualTemplateElement.SELECT_ACTION_ID);
        if (shortcut != null) {
            tooltip = RefactoringLocalize.inplaceOptionsTooltipShortcut(KeymapUtil.getShortcutText(shortcut));
        }
        return new SelectableInlayButton(
            settingsButton(INLINE_REFACTORING_SETTINGS_DEFAULT, LocalizeValue.empty()),
            settingsButton(INLINE_REFACTORING_SETTINGS_FOCUSED, LocalizeValue.empty()),
            settingsButton(INLINE_REFACTORING_SETTINGS_HOVERED, tooltip)
        ) {
            @Override
            @RequiredUIAccess
            public void handleClick(Inlay<?> inlay, int segmentIndex, EditorMouseEvent event, boolean controlDown) {
                super.handleClick(inlay, segmentIndex, event, controlDown);
                onClick.accept(event);
            }
        };
    }

    private static ContentInlayRenderer settingsButton(TextAttributesKey background, LocalizeValue tooltip) {
        InlayContent content =
            InlayContent.of(List.of(new InlayContentSegment("", background, PlatformIconGroup.actionsInlaygear())));
        return new ButtonPresentation(() -> content, tooltip);
    }

    @RequiredUIAccess
    @RequiredReadAction
    public static @Nullable Inlay<ContentInlayRenderer> createRenameSettingsInlay(
        TemplateState templateState,
        int offset,
        PsiNamedElement elementToRename,
        Runnable restart
    ) {
        RenamePsiElementProcessor processor = RenamePsiElementProcessor.forElement(elementToRename);
        TextOptions initOptions = new TextOptions(
            processor.isToSearchInComments(elementToRename),
            TextOccurrencesUtil.isSearchTextOccurencesEnabled(elementToRename)
                ? processor.isToSearchForTextOccurrences(elementToRename)
                : null
        );
        return createRenameSettingsInlay(templateState, offset, initOptions, options -> {
            Boolean commentStringOccurrences = options.commentStringOccurrences();
            if (commentStringOccurrences != null) {
                processor.setToSearchInComments(elementToRename, commentStringOccurrences);
            }
            Boolean textOccurrences = options.textOccurrences();
            if (textOccurrences != null) {
                processor.setToSearchForTextOccurrences(elementToRename, textOccurrences);
            }
            restart.run();
        });
    }

    @RequiredUIAccess
    static @Nullable Inlay<ContentInlayRenderer> createRenameSettingsInlay(
        TemplateState templateState,
        int offset,
        TextOptions initOptions,
        Consumer<TextOptions> optionsListener
    ) {
        if (initOptions.isEmpty()) {
            return null;
        }

        Editor editor = templateState.getEditor();

        LocalizeValue tooltip = RefactoringLocalize.inlayRenameTooltipHeader();
        if (initOptions.commentStringOccurrences() != null) {
            tooltip = LocalizeValue.join(tooltip, RefactoringLocalize.inlayRenameTooltipCommentsStrings());
        }
        if (initOptions.textOccurrences() != null) {
            tooltip = LocalizeValue.join(tooltip, RefactoringLocalize.inlayRenameTooltipNonCode());
        }

        Shortcut shortcut = KeymapUtil.getPrimaryShortcut(VirtualTemplateElement.SELECT_ACTION_ID);
        if (shortcut != null) {
            LocalizeValue advertisement = RefactoringLocalize.inlayRenameTooltipTabAdvertisement(KeymapUtil.getShortcutText(shortcut));
            tooltip = LocalizeValue.join(tooltip, advertisement);
        }

        // which of the options are on, as the icons of the button show them
        SimpleReference<TextOptions> shownOptions = SimpleReference.create(initOptions);

        SelectableInlayPresentation presentation = new SelectableInlayButton(
            renameButton(shownOptions, INLINE_REFACTORING_SETTINGS_DEFAULT, LocalizeValue.empty()),
            renameButton(shownOptions, INLINE_REFACTORING_SETTINGS_FOCUSED, LocalizeValue.empty()),
            renameButton(shownOptions, INLINE_REFACTORING_SETTINGS_HOVERED, tooltip)
        );

        SelectableTemplateElement templateElement = new SelectableTemplateElement(presentation);

        SimpleReference<Inlay<ContentInlayRenderer>> inlayReference = SimpleReference.create();
        Component panel = renamePanel(editor, initOptions, newOptions -> {
            TextOptions shown = shownOptions.get();
            shownOptions.set(new TextOptions(
                newOptions.commentStringOccurrences() != null ? newOptions.commentStringOccurrences() : shown.commentStringOccurrences(),
                newOptions.textOccurrences() != null ? newOptions.textOccurrences() : shown.textOccurrences()
            ));
            Inlay<ContentInlayRenderer> button = inlayReference.get();
            if (button != null && button.isValid()) {
                button.update();
            }
            optionsListener.accept(newOptions);
        });
        Inlay<ContentInlayRenderer> inlay =
            createNavigatableButtonWithPopup(templateState, offset, presentation, panel, templateElement, false);
        inlayReference.set(inlay);
        return inlay;
    }

    private static ContentInlayRenderer renameButton(
        SimpleReference<TextOptions> shownOptions,
        TextAttributesKey background,
        LocalizeValue tooltip
    ) {
        return new ButtonPresentation(
            () -> {
                TextOptions options = shownOptions.get();
                List<InlayContentSegment> segments = new ArrayList<>(2);
                Boolean commentStringOccurrences = options.commentStringOccurrences();
                if (commentStringOccurrences != null) {
                    Image icon = commentStringOccurrences
                        ? PlatformIconGroup.actionsInlayrenameincommentsactive()
                        : PlatformIconGroup.actionsInlayrenameincomments();
                    segments.add(new InlayContentSegment("", background, icon));
                }
                Boolean textOccurrences = options.textOccurrences();
                if (textOccurrences != null) {
                    Image icon = textOccurrences
                        ? PlatformIconGroup.actionsInlayrenameinnocodefilesactive()
                        : PlatformIconGroup.actionsInlayrenameinnocodefiles();
                    segments.add(new InlayContentSegment("", background, icon));
                }
                return InlayContent.of(segments);
            },
            tooltip
        );
    }

    @RequiredUIAccess
    private static Component renamePanel(Editor editor, TextOptions initOptions, Consumer<TextOptions> optionsListener) {
        AnAction renameAction = ActionManager.getInstance().getAction(IdeActions.ACTION_RENAME);
        // model
        SimpleReference<TextOptions> model = SimpleReference.create(initOptions);

        VerticalLayout options = VerticalLayout.create();
        Boolean commentsStringsOccurrences = initOptions.commentStringOccurrences();
        if (commentsStringsOccurrences != null) {
            CheckBox checkBox = CheckBox.create(RefactoringLocalize.commentsAndStrings(), commentsStringsOccurrences);
            checkBox.addValueListener(event -> {
                model.set(new TextOptions(checkBox.getValueOrError(), model.get().textOccurrences()));
                optionsListener.accept(model.get());
            });
            options.add(
                HorizontalLayout.create(Space.X_SMALL)
                    .add(checkBox)
                    .add(ImageBox.create(PlatformIconGroup.actionsInlayrenameincomments()))
            );
        }
        Boolean textOccurrences = initOptions.textOccurrences();
        if (textOccurrences != null) {
            CheckBox checkBox = CheckBox.create(RefactoringLocalize.textOccurrences(), textOccurrences);
            checkBox.addValueListener(event -> {
                model.set(new TextOptions(model.get().commentStringOccurrences(), checkBox.getValueOrError()));
                optionsListener.accept(model.get());
            });
            options.add(
                HorizontalLayout.create(Space.X_SMALL)
                    .add(checkBox)
                    .add(ImageBox.create(PlatformIconGroup.actionsInlayrenameinnocodefiles()))
            );
        }

        Label shortcut = Label.create(LocalizeValue.of(KeymapUtil.getFirstKeyboardShortcutText(renameAction)));
        shortcut.setForegroundColor(ComponentColors.INFO_FOREGROUND);
        shortcut.addStyle(LabelStyle.FONT_SMALL);

        VerticalLayout panel = VerticalLayout.create();
        panel.add(LabeledLayout.create(RefactoringLocalize.inlayRenameAlsoRenameOptionsTitle(), options));
        panel.add(
            HorizontalLayout.create(Space.X_SMALL)
                .add(Hyperlink.create(RefactoringLocalize.inlayRenameLinkLabelMoreOptions(), event -> doRename(editor, renameAction, null)))
                .add(shortcut)
        );

        DumbAwareAction
            .create(e -> doRename(editor, renameAction, e))
            .registerCustomShortcutSet(KeymapUtil.getActiveKeymapShortcuts(IdeActions.ACTION_RENAME), panel);
        return panel;
    }

    @RequiredUIAccess
    private static void doRename(Editor editor, AnAction renameAction, @Nullable AnActionEvent anActionEvent) {
        AnActionEvent event = AnActionEvent.createFromDataContext(
            anActionEvent != null ? anActionEvent.getPlace() : ActionPlaces.UNKNOWN,
            renameAction.getTemplatePresentation().clone(),
            editor.getDataContext()
        );
        ActionManager.getInstance().performActionDumbAware(renameAction, event);
    }

    private static @Nullable TemplateState getTemplateState(Editor editor) {
        Project project = editor.getProject();
        if (project == null) {
            return null;
        }
        TemplateState templateState = TemplateManager.getInstance(project).getTemplateState(editor);
        return templateState == null || templateState.isFinished() ? null : templateState;
    }

    /**
     * @param commentStringOccurrences {@code null} means the option is not supported
     * @param textOccurrences          {@code null} means the option is not supported
     */
    record TextOptions(@Nullable Boolean commentStringOccurrences, @Nullable Boolean textOccurrences) {
        boolean isEmpty() {
            return commentStringOccurrences == null && textOccurrences == null;
        }
    }

    /**
     * A part of a button: what it shows and the tooltip it has, with nothing to do on a click of its own.
     */
    private static final class ButtonPresentation implements ContentInlayRenderer {
        private final Supplier<InlayContent> myContent;
        private final LocalizeValue myTooltip;

        private ButtonPresentation(Supplier<InlayContent> content, LocalizeValue tooltip) {
            myContent = content;
            myTooltip = tooltip;
        }

        @Override
        public InlayContent getContent(Inlay<?> inlay) {
            return myContent.get();
        }

        @Override
        public LocalizeValue getTooltip(Inlay<?> inlay, int segmentIndex) {
            return myTooltip;
        }
    }
}
