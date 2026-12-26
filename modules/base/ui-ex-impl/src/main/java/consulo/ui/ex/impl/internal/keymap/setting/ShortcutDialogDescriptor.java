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

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.ex.action.MouseShortcut;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.impl.internal.keymap.KeymapGroupImpl;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.localize.KeyMapLocalize;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Asks for a shortcut of an action, and names the actions which have it already.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
abstract class ShortcutDialogDescriptor extends DialogDescriptor {
    private static final String PATH_SEPARATOR = " | ";

    private final Keymap myKeymap;
    private final String myActionId;
    private final KeymapGroupImpl myMainGroup;

    private final VerticalLayout myConflictsLayout = VerticalLayout.create(Space.SMALL);
    private final DockLayout myConflictsPanel = DockLayout.create();

    @RequiredUIAccess
    ShortcutDialogDescriptor(LocalizeValue title, Keymap keymap, String actionId, KeymapGroupImpl mainGroup) {
        super(title);
        myKeymap = keymap;
        myActionId = actionId;
        myMainGroup = mainGroup;
    }

    /**
     * The actions other than the given one which the shortcut would be taken from, each with the shortcuts in the way.
     */
    static Map<String, List<Shortcut>> findConflicts(Keymap keymap, String actionId, Shortcut shortcut) {
        Map<String, List<Shortcut>> result = new LinkedHashMap<>();
        if (shortcut instanceof KeyboardShortcut keyboardShortcut) {
            for (Map.Entry<String, ArrayList<KeyboardShortcut>> entry : keymap.getConflicts(actionId, keyboardShortcut).entrySet()) {
                result.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
        }
        else if (shortcut instanceof MouseShortcut mouseShortcut) {
            for (String id : keymap.getActionIds(mouseShortcut)) {
                if (!id.equals(actionId)) {
                    result.put(id, List.of(shortcut));
                }
            }
        }
        return result;
    }

    @Nullable
    abstract Shortcut getShortcut();

    @RequiredUIAccess
    abstract Component createShortcutComponent();

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        Label conflictsLabel = Label.create(KeyMapLocalize.dialogConflictsText());
        conflictsLabel.setImage(PlatformIconGroup.generalBalloonwarning());
        myConflictsPanel.top(conflictsLabel);
        myConflictsPanel.center(ScrollableLayout.create(myConflictsLayout));

        VerticalLayout top = VerticalLayout.create(Space.LARGE);
        top.add(createActionComponent(myActionId));
        top.add(createShortcutComponent());
        top.paddingBuilder().bottomSet(Space.LARGE).apply();

        DockLayout layout = DockLayout.create();
        layout.top(top);
        layout.center(myConflictsPanel);

        updateConflicts();
        return layout;
    }

    @RequiredUIAccess
    final void shortcutChanged() {
        updateConflicts();
        updateOkButtonState();
    }

    @RequiredUIAccess
    private void updateConflicts() {
        myConflictsLayout.removeAll();
        Shortcut shortcut = getShortcut();
        Map<String, List<Shortcut>> conflicts = shortcut == null ? Map.of() : findConflicts(myKeymap, myActionId, shortcut);
        for (String actionId : conflicts.keySet()) {
            myConflictsLayout.add(createActionComponent(actionId));
        }
        myConflictsPanel.setVisible(!conflicts.isEmpty());
    }

    @RequiredUIAccess
    private Component createActionComponent(String actionId) {
        String path = myMainGroup.getActionQualifiedPath(actionId, true);
        int separator = path == null ? -1 : path.lastIndexOf(PATH_SEPARATOR);
        if (path == null || separator < 0) {
            return Label.create(LocalizeValue.of(path == null ? actionId : path));
        }

        Label group = Label.create(KeyMapLocalize.shortcutInGroupText(path.substring(0, separator)));
        group.setForegroundColor(ComponentColors.INFO_FOREGROUND);

        HorizontalLayout layout = HorizontalLayout.create(Space.SMALL);
        layout.add(Label.create(LocalizeValue.of(path.substring(separator + PATH_SEPARATOR.length()))));
        layout.add(group);
        return layout;
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return getShortcut() != null;
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(420, 320);
    }
}
