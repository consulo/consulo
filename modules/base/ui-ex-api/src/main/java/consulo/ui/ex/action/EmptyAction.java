/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.ui.ex.action;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;

import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.util.ActionUtil;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import javax.swing.*;

/**
 * This class purpose is to reserve action-id in a plugin.xml so the action appears in Keymap.
 * Then Keymap assignments can be used for non-registered actions created on runtime.
 *
 * Another usage is to override (hide) already registered actions by means of plugin.xml, see {@link EmptyActionGroup} as well.
 *
 * @author Gregory.Shrago
 * @author Konstantin Bulenkov
 * @see EmptyActionGroup
 */
public final class EmptyAction extends AnAction implements AnActionWithSyncUpdate {
    private boolean myEnabled;

    public EmptyAction() {
    }

    public EmptyAction(boolean enabled) {
        myEnabled = enabled;
    }

    public EmptyAction(@Nullable String text, @Nullable String description, @Nullable Image icon) {
        super(text, description, icon);
    }

    public EmptyAction(LocalizeValue text) {
        super(text);
    }

    public EmptyAction(LocalizeValue text, LocalizeValue description) {
        super(text, description);
    }

    public EmptyAction(LocalizeValue text, LocalizeValue description, @Nullable Image icon) {
        super(text, description, icon);
    }

    public static AnAction createEmptyAction(@Nullable String name, @Nullable Image icon, boolean alwaysEnabled) {
        EmptyAction emptyAction = new EmptyAction(name, null, icon);
        emptyAction.myEnabled = alwaysEnabled;
        return emptyAction;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(myEnabled);
    }

    public static void setupAction(AnAction action, String id, @Nullable JComponent component) {
        ActionUtil.mergeFrom(action, id).registerCustomShortcutSet(component, null);
    }

    public static void registerActionShortcuts(JComponent component, JComponent fromComponent) {
        ActionUtil.copyRegisteredShortcuts(component, fromComponent);
    }

    /**
     * Registers global action on a component with a custom shortcut set.
     * <p>
     * ActionManager.getInstance().getAction(id).registerCustomShortcutSet(shortcutSet, component) shouldn't be used directly,
     * because it will erase shortcuts, assigned to this action in keymap.
     */
    public static AnAction registerWithShortcutSet(String id, ShortcutSet shortcutSet, JComponent component) {
        AnAction newAction = wrap(ActionManager.getInstance().getAction(id));
        newAction.registerCustomShortcutSet(shortcutSet, component);
        return newAction;
    }

    /**
     * Registers global action on a component with a custom shortcut set.
     * <p>
     * When the action is not enabled, the key goes on to the component as if nothing was registered.
     */
    @RequiredUIAccess
    public static AnAction registerWithShortcutSet(String id, ShortcutSet shortcutSet, Component component) {
        AnAction newAction = wrap(ActionManager.getInstance().getAction(id));
        newAction.registerCustomShortcutSet(shortcutSet, component);
        return newAction;
    }

    /**
     * Creates proxy action
     * <p>
     * It allows to alter template presentation and shortcut set without affecting original action,
     */
    public static AnAction wrap(AnAction action) {
        return action instanceof ActionGroup ?
            new MyDelegatingActionGroup(((ActionGroup) action)) :
            new MyDelegatingAction(action);
    }

    public static class MyDelegatingAction extends AnAction implements AnActionWithAsyncUpdate {

        private final AnAction myDelegate;

        public MyDelegatingAction(AnAction action) {
            myDelegate = action;
            copyFrom(action);
            setEnabledInModalContext(action.isEnabledInModalContext());
        }

        @Override
        public Coroutine<?, ?> updateAsync(AnActionEvent e) {
            return Coroutine.first(CompletableFutureStep.<Object, Presentation>await(ignored -> e.getUpdateSession().presentation(myDelegate)))
                .then(CodeExecution.consume(presentation -> e.getPresentation().copyFrom(presentation)));
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myDelegate.actionPerformed(e);
        }

        @Override
        public boolean isDumbAware() {
            return myDelegate.isDumbAware();
        }

        @Override
        public boolean isInInjectedContext() {
            return myDelegate.isInInjectedContext();
        }
    }

    public static class MyDelegatingActionGroup extends ActionGroup implements AnActionWithAsyncUpdate {
        
        private final ActionGroup myDelegate;

        public MyDelegatingActionGroup(ActionGroup action) {
            myDelegate = action;
            copyFrom(action);
            setEnabledInModalContext(action.isEnabledInModalContext());
        }

        
        public ActionGroup getDelegate() {
            return myDelegate;
        }

        @Override
        public boolean isPopup() {
            return myDelegate.isPopup();
        }

        
        @Override
        public AnAction[] getChildren(@Nullable AnActionEvent e) {
            return myDelegate.getChildren(e);
        }

        @Override
        public Coroutine<?, ?> updateAsync(AnActionEvent e) {
            return Coroutine.first(CompletableFutureStep.<Object, Presentation>await(ignored -> e.getUpdateSession().presentation(myDelegate)))
                .then(CodeExecution.consume(presentation -> e.getPresentation().copyFrom(presentation)));
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myDelegate.actionPerformed(e);
        }

        @Override
        public boolean isDumbAware() {
            return myDelegate.isDumbAware();
        }

        @Override
        public boolean isInInjectedContext() {
            return myDelegate.isInInjectedContext();
        }

        @Override
        public boolean hideIfNoVisibleChildren() {
            return myDelegate.hideIfNoVisibleChildren();
        }

        @Override
        public boolean disableIfNoVisibleChildren() {
            return myDelegate.disableIfNoVisibleChildren();
        }
    }

    public static class DelegatingCompactActionGroup extends MyDelegatingActionGroup implements CompactActionGroup {
        public DelegatingCompactActionGroup(ActionGroup action) {
            super(action);
        }
    }
}
