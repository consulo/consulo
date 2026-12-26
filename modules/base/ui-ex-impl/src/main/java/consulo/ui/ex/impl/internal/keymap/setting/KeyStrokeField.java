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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.ui.ex.KeyStrokeBox;
import consulo.ui.ex.action.*;
import consulo.ui.ex.action.util.ShortcutUtil;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.layout.DockLayout;

import java.util.List;

/**
 * A key stroke box together with a menu of the strokes which cannot be pressed in it, see {@link KeyStrokeBox}.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class KeyStrokeField {
    private static final List<KeyStroke> SPECIAL_KEY_STROKES = List.of(
        KeyStroke.pressed(KeyCode.ENTER),
        KeyStroke.pressed(KeyCode.ESCAPE),
        KeyStroke.pressed(KeyCode.TAB),
        KeyStroke.pressed(KeyCode.TAB, ModifiedInputDetails.Modifier.SHIFT)
    );

    private class SetKeyStrokeAction extends DumbAwareAction {
        private final KeyStroke myKeyStroke;

        SetKeyStrokeAction(KeyStroke keyStroke) {
            super(KeyMapLocalize.shortcutSetActionText(ShortcutUtil.getKeystrokeText(keyStroke)));
            myKeyStroke = keyStroke;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            myBox.setValue(myKeyStroke);
        }
    }

    private final KeyStrokeBox myBox = KeyStrokeBox.create();
    private final DockLayout myLayout = DockLayout.create();
    private final Component myToolbarComponent;

    @RequiredUIAccess
    KeyStrokeField() {
        myBox.setPlaceholder(KeyMapLocalize.keyStrokeBoxPlaceholder());

        DefaultActionGroup specialKeys = new DefaultActionGroup(KeyMapLocalize.keyStrokeSpecialKeysActionText(), true);
        specialKeys.getTemplatePresentation().setIcon(PlatformIconGroup.generalInlineadd());
        for (KeyStroke keyStroke : SPECIAL_KEY_STROKES) {
            specialKeys.add(new SetKeyStrokeAction(keyStroke));
        }

        ActionToolbar toolbar = ActionToolbarFactory.getInstance()
            .createActionToolbar(ActionPlaces.UNKNOWN, ActionGroup.newImmutableBuilder().add(specialKeys).build(), ActionToolbar.Style.INPLACE);
        toolbar.setTargetUIComponent(myBox);
        myToolbarComponent = toolbar.getUIComponent();

        myLayout.center(myBox);
        myLayout.right(myToolbarComponent);
    }

    KeyStrokeBox getBox() {
        return myBox;
    }

    Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    void setEnabled(boolean enabled) {
        myBox.setEnabled(enabled);
        myToolbarComponent.setEnabled(enabled);
    }
}
