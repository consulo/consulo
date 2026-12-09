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

import consulo.codeEditor.ContentInlayRenderer;
import consulo.codeEditor.DefaultLanguageHighlighterColors;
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
import consulo.language.editor.template.TemplateState;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.undoRedo.CommandProcessor;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * The options of an in-place refactoring - whether the variable it introduces is final, say - behind a gear right after
 * the name the user types: a click shows them in a popup, and the gear goes away with the template. Every frontend draws
 * and clicks it, as it is given by its content alone.
 *
 * @author VISTALL
 * @since 2026-12-10
 */
public final class TemplateSettingsInlay implements ContentInlayRenderer {
    private final TemplateState myTemplateState;
    private final Supplier<Component> myOptions;
    // the options are shown: the gear looks pressed
    private boolean mySelected;

    private TemplateSettingsInlay(TemplateState templateState, Supplier<Component> options) {
        myTemplateState = templateState;
        myOptions = options;
    }

    /**
     * @param offset  where the gear goes, the end of the name
     * @param options the options, built each time the popup shows
     */
    @RequiredUIAccess
    public static @Nullable Inlay<TemplateSettingsInlay> create(TemplateState templateState, int offset, Supplier<Component> options) {
        TemplateSettingsInlay renderer = new TemplateSettingsInlay(templateState, options);
        Inlay<TemplateSettingsInlay> inlay = templateState.getEditor().getInlayModel().addInlineElement(offset, true, renderer);
        if (inlay != null) {
            Disposer.register(templateState, inlay);
            VirtualTemplateElement.installOnTemplate(templateState, state -> renderer.showOptions(inlay));
        }
        return inlay;
    }

    @Override
    public InlayContent getContent(Inlay<?> inlay) {
        TextAttributesKey background = mySelected
            ? DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_FOCUSED
            : DefaultLanguageHighlighterColors.INLINE_REFACTORING_SETTINGS_DEFAULT;
        return InlayContent.of(List.of(new InlayContentSegment("", background, PlatformIconGroup.generalGearplain())));
    }

    @Override
    public boolean hasClickAction(Inlay<?> inlay, int segmentIndex) {
        return true;
    }

    @Override
    public boolean hasPlainClickAction(Inlay<?> inlay, int segmentIndex) {
        return true;
    }

    @Override
    public LocalizeValue getTooltip(Inlay<?> inlay, int segmentIndex) {
        Shortcut shortcut = KeymapUtil.getPrimaryShortcut(VirtualTemplateElement.SELECT_ACTION_ID);
        return shortcut == null
            ? RefactoringLocalize.inplaceOptionsTooltip()
            : RefactoringLocalize.inplaceOptionsTooltipShortcut(KeymapUtil.getShortcutText(shortcut));
    }

    @Override
    @RequiredUIAccess
    public void handleClick(Inlay<?> inlay, int segmentIndex, EditorMouseEvent event, boolean controlDown) {
        showOptions(inlay);
    }

    @RequiredUIAccess
    private void showOptions(Inlay<?> inlay) {
        if (mySelected || !inlay.isValid()) {
            return;
        }
        Editor editor = inlay.getEditor();
        Component options = myOptions.get();
        options.paddingBuilder().topSet(Space.SMALL).bottomSet(Space.X_SMALL).horizontalSet(Space.MEDIUM).apply();
        JBPopup popup = JBPopupFactory.getInstance().createComponentPopupBuilder(options, options).setRequestFocus(true).createPopup();
        popup.addListener(new JBPopupListener() {
            @Override
            public void onClosed(LightweightWindowEvent event) {
                setSelected(inlay, false);
            }
        });
        Disposer.register(inlay, popup);

        // enter in the options is enter in the template: they are put away and the name is taken
        DumbAwareAction.create(e -> {
            popup.cancel();
            if (!myTemplateState.isFinished()) {
                CommandProcessor.getInstance().newCommand().project(editor.getProject()).run(myTemplateState::nextTab);
            }
        }).registerCustomShortcutSet(KeymapUtil.getActiveKeymapShortcuts(IdeActions.ACTION_EDITOR_ENTER), options, popup);
        setSelected(inlay, true);
        // the names offered for the variable give way to its options, as they do when the popup takes the focus from the
        // editor - a frontend which keeps the lookup open past that would cover the popup with it
        LookupEx lookup = LookupManager.getActiveLookup(editor);
        if (lookup != null) {
            lookup.hideLookup(true);
        }
        EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
    }

    private void setSelected(Inlay<?> inlay, boolean selected) {
        mySelected = selected;
        if (inlay.isValid()) {
            inlay.update();
        }
    }
}
