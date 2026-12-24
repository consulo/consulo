/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.desktop.awt.ui.keymap;

import consulo.desktop.awt.wm.FocusManagerImpl;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.desktop.awt.ui.IdeEventQueue;

import consulo.ui.ex.awt.AWTConstants;
import consulo.ui.ex.impl.internal.action.ActionImplUtil;
import consulo.ui.ex.impl.internal.action.ActionRunnerAsync;
import consulo.ide.impl.idea.openapi.keymap.impl.ActionProcessor;
import consulo.ui.ex.impl.internal.keymap.KeymapManagerImpl;
import consulo.ide.impl.idea.openapi.keymap.impl.ui.MouseShortcutPanel;
import consulo.desktop.awt.ui.impl.glassPane.IdeGlassPaneImpl;
import consulo.ide.impl.idea.util.ReflectionUtil;
import consulo.platform.Platform;
import consulo.project.ui.wm.IdeFrame;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awt.UIExAWTDataKey;
import consulo.ui.ex.awt.UIUtil;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.KeymapManager;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.*;

import static java.awt.event.MouseEvent.*;

/**
 * Current implementation of the dispatcher is intended to filter mouse event addressed to
 * the editor. Also it allows to map middle mouse's button to some action.
 *
 * @author Vladimir Kondratyev
 * @author Konstantin Bulenkov
 */
public final class IdeMouseEventDispatcher {
    private final BasePresentationFactory myPresentationFactory = new BasePresentationFactory();
    private final ArrayList<AnAction> myActions = new ArrayList<>(1);
    private final Map<Container, BlockState> myRootPane2BlockedId = new HashMap<>();
    private boolean myPressedModifiersStored;
    @AWTConstants.InputEventMask
    private int myModifiers;
    @AWTConstants.InputEventMask
    private int myModifiersEx;

    private static boolean myForceTouchIsAllowed = true;

    public static void forbidForceTouch() {
        myForceTouchIsAllowed = false;
    }

    public static boolean isForceTouchAllowed() {
        return myForceTouchIsAllowed;
    }

    // Don't compare MouseEvent ids. Swing has wrong sequence of events: first is mouse_clicked(500)
    // then mouse_pressed(501), mouse_released(502) etc. Here, mouse events sorted so we can compare
    // theirs ids to properly use method blockNextEvents(MouseEvent)
    private static final List<Integer> SWING_EVENTS_PRIORITY = Arrays.asList(MOUSE_PRESSED, MOUSE_ENTERED, MOUSE_EXITED, MOUSE_MOVED, MOUSE_DRAGGED, MOUSE_WHEEL, MOUSE_RELEASED, MOUSE_CLICKED);

    public IdeMouseEventDispatcher() {
    }

    private void fillActionsList(Component component, MouseShortcut mouseShortcut, boolean isModalContext) {
        myActions.clear();

        // here we try to find "local" shortcuts
        for (; component != null; component = component.getParent()) {
            if (component instanceof JComponent) {
                for (AnAction action : ActionImplUtil.getActions((JComponent) component)) {
                    for (Shortcut shortcut : action.getShortcutSet().getShortcuts()) {
                        if (mouseShortcut.equals(shortcut) && !myActions.contains(action)) {
                            myActions.add(action);
                        }
                    }
                }
                // once we've found a proper local shortcut(s), we exit
                if (!myActions.isEmpty()) {
                    return;
                }
            }
        }

        // search in main keymap
        if (KeymapManagerImpl.ourKeymapManagerInitialized) {
            KeymapManager keymapManager = KeymapManager.getInstance();
            if (keymapManager != null) {
                Keymap keymap = keymapManager.getActiveKeymap();
                String[] actionIds = keymap.getActionIds(mouseShortcut);

                ActionManager actionManager = ActionManager.getInstance();
                for (String actionId : actionIds) {
                    AnAction action = actionManager.getAction(actionId);

                    if (action == null) {
                        continue;
                    }

                    if (isModalContext && !action.isEnabledInModalContext()) {
                        continue;
                    }

                    if (!myActions.contains(action)) {
                        myActions.add(action);
                    }
                }
            }
        }
    }

    /**
     * @return <code>true</code> if and only if the passed event is already dispatched by the
     * <code>IdeMouseEventDispatcher</code> and there is no need for any other processing of the event.
     * If the method returns <code>false</code> then it means that the event should be delivered
     * to normal event dispatching.
     */
    @RequiredUIAccess
    public boolean dispatchMouseEvent(MouseEvent e) {
        Component c = e.getComponent();

        //frame activation by mouse click
        if (e.getID() == MOUSE_PRESSED && !c.hasFocus()) {
            if (c instanceof Window) {
                Window awtWindow = (Window) c;

                consulo.ui.Window uiWindow = TargetAWT.from(awtWindow);

                IdeFrame ideFrame = uiWindow == null ? null : uiWindow.getUserData(IdeFrame.KEY);
                if (ideFrame != null) {
                    IdeFocusManager focusManager = IdeFocusManager.getGlobalInstance();
                    if (focusManager instanceof FocusManagerImpl) {
                        Component at = SwingUtilities.getDeepestComponentAt(c, e.getX(), e.getY());
                        if (at != null && at.isFocusable()) {
                            ((FocusManagerImpl) focusManager).setLastFocusedAtDeactivation(ideFrame, at);
                        }
                    }
                }
            }
        }

        if (Platform.current().os().isUnix() && e.isPopupTrigger() && e.getButton() != 3) {
            // we can do better than silly triggering popup on everything but left click
            resetPopupTrigger(e);
        }

        boolean ignore = false;
        if (!(e.getID() == MouseEvent.MOUSE_PRESSED || e.getID() == MouseEvent.MOUSE_RELEASED || e.getID() == MOUSE_WHEEL && 0 < e.getModifiersEx() || e.getID() == MOUSE_CLICKED)) {
            ignore = true;
        }

        patchClickCount(e);

        int clickCount = e.getClickCount();
        int button = TargetAWT.toMouseShortcutButton(e);
        if (button == MouseShortcut.BUTTON_WHEEL_UP || button == MouseShortcut.BUTTON_WHEEL_DOWN) {
            clickCount = 1;
        }

        if (e.isConsumed() ||
            e.isPopupTrigger() ||
            (button > 3 ? e.getID() != MOUSE_PRESSED && e.getID() != MOUSE_WHEEL : e.getID() != MOUSE_RELEASED) ||
            clickCount < 1 ||
            button == NOBUTTON) { // See #16995. It did happen
            ignore = true;
        }

        @AWTConstants.InputEventMask int modifiers = e.getModifiers();
        @AWTConstants.InputEventMask int modifiersEx = e.getModifiersEx();
        if (e.getID() == MOUSE_PRESSED) {
            myPressedModifiersStored = true;
            myModifiers = modifiers;
            myModifiersEx = modifiersEx;
        }
        else if (e.getID() == MOUSE_RELEASED) {
            myForceTouchIsAllowed = true;
            if (myPressedModifiersStored) {
                myPressedModifiersStored = false;
                modifiers = myModifiers;
                modifiersEx = myModifiersEx;
            }
        }

        JRootPane root = findRoot(e);
        if (root != null) {
            BlockState blockState = myRootPane2BlockedId.get(root);
            if (blockState != null) {
                if (SWING_EVENTS_PRIORITY.indexOf(blockState.currentEventId) < SWING_EVENTS_PRIORITY.indexOf(e.getID())) {
                    blockState.currentEventId = e.getID();
                    if (blockState.blockMode == IdeEventQueue.BlockMode.COMPLETE) {
                        return true;
                    }
                    else {
                        ignore = true;
                    }
                }
                else {
                    myRootPane2BlockedId.remove(root);
                }
            }
        }

        if (c == null) {
            throw new IllegalStateException("component cannot be null");
        }
        c = SwingUtilities.getDeepestComponentAt(c, e.getX(), e.getY());

        if (c instanceof IdeGlassPaneImpl) {
            c = ((IdeGlassPaneImpl) c).getTargetComponentFor(e);
        }

        if (c == null) { // do nothing if component doesn't contains specified point
            return false;
        }

        if (c instanceof MouseShortcutPanel || c.getParent() instanceof MouseShortcutPanel) {
            return false; // forward mouse processing to the special shortcut panel
        }

        if (ignore) {
            return false;
        }

        // avoid "cyclic component initialization error" in case of dialogs shown because of component initialization failure
        if (!KeymapManagerImpl.ourKeymapManagerInitialized) {
            return false;
        }

        MouseShortcut shortcut = new MouseShortcut(button, TargetAWT.fromModifiers(modifiersEx), clickCount);
        fillActionsList(c, shortcut, IdeKeyEventDispatcher.isModalContext(c));

        if (ActionRunnerAsync.ENABLED) {
            boolean processed = false;
            if (!myActions.isEmpty()) {
                DataContext dataContext = DataManager.getInstance().getDataContext(c);
                processed = IdeEventQueue.getInstance().getKeyEventDispatcher().processAction(
                    e,
                    ActionPlaces.MOUSE_SHORTCUT,
                    dataContext,
                    new ArrayList<>(myActions),
                    newMouseActionProcessor(modifiers),
                    myPresentationFactory
                );
            }
            if (processed) {
                // the original event must not reach the component: either the action will be performed,
                // or an event copy will be re-dispatched when no action turns out to be enabled
                e.consume();
                return true;
            }
            return e.getButton() > 3;
        }

        ActionManagerEx actionManager = ActionManagerEx.getInstanceEx();
        AnAction[] actions = myActions.toArray(new AnAction[myActions.size()]);
        for (AnAction action : actions) {
            DataContext dataContext = DataManager.getInstance().getDataContext(c);

            Component context = dataContext.getData(UIExAWTDataKey.CONTEXT_COMPONENT);

            if (context != null && !context.isShowing()) {
                continue;
            }

            Presentation presentation = myPresentationFactory.getPresentation(action);

            AnActionEvent actionEvent = new AnActionEvent(e, dataContext, ActionPlaces.MOUSE_SHORTCUT, presentation, ActionManager.getInstance(), modifiers);

            if (ActionImplUtil.lastUpdateAndCheckDumb(action, actionEvent, false)) {
                actionManager.fireBeforeActionPerformed(action, dataContext, actionEvent);

                ActionImplUtil.performActionDumbAware(action, actionEvent);

                actionManager.fireAfterActionPerformed(action, dataContext, actionEvent);

                e.consume();
            }
        }
        return e.getButton() > 3;
    }

    private static ActionProcessor newMouseActionProcessor(@AWTConstants.InputEventMask int modifiers) {
        return new ActionProcessor() {
            @Override
            public AnActionEvent createEvent(
                InputEvent inputEvent,
                Component component,
                DataContext context,
                String place,
                Presentation presentation,
                ActionManager manager
            ) {
                return new AnActionEvent(inputEvent, context, place, presentation, manager, modifiers);
            }

            @Override
            public void onUpdatePassed(InputEvent inputEvent, AnAction action, AnActionEvent actionEvent) {
            }

            @Override
            public void performAction(InputEvent e, AnAction action, AnActionEvent actionEvent) {
                e.consume();
                ActionImplUtil.performActionDumbAware(action, actionEvent);
            }
        };
    }

    private static void resetPopupTrigger(MouseEvent e) {
        ReflectionUtil.setField(MouseEvent.class, e, boolean.class, "popupTrigger", false);
    }

    /**
     * This method patches event if it concerns side buttons like 4 (Backward) or 5 (Forward)
     * AND it's not single-click event. We won't support double-click for side buttons.
     * Also some JDK bugs produce zero-click events for side buttons.
     *
     * @return true if event was patched
     */
    public static boolean patchClickCount(MouseEvent e) {
        if (e.getClickCount() != 1 && e.getButton() > 3) {
            ReflectionUtil.setField(MouseEvent.class, e, int.class, "clickCount", 1);
            return true;
        }
        return false;
    }

    public void blockNextEvents(MouseEvent e, IdeEventQueue.BlockMode blockMode) {
        JRootPane root = findRoot(e);
        if (root == null) {
            return;
        }

        myRootPane2BlockedId.put(root, new BlockState(e.getID(), blockMode));
    }

    private static @Nullable JRootPane findRoot(MouseEvent e) {
        Component parent = UIUtil.findUltimateParent(e.getComponent());
        JRootPane root = null;

        if (parent instanceof JWindow) {
            root = ((JWindow) parent).getRootPane();
        }
        else if (parent instanceof JDialog) {
            root = ((JDialog) parent).getRootPane();
        }
        else if (parent instanceof JFrame) {
            root = ((JFrame) parent).getRootPane();
        }

        return root;
    }

    public static void requestFocusInNonFocusedWindow(MouseEvent event) {
        if (event.getID() == MOUSE_PRESSED) {
            // request focus by mouse pressed before focus settles down
            requestFocusInNonFocusedWindow(event.getComponent());
        }
    }

    private static void requestFocusInNonFocusedWindow(@Nullable Component component) {
        Window window = UIUtil.getWindow(component);
        if (window != null && !UIUtil.isFocusAncestor(window)) {
            Component focusable = UIUtil.isFocusable(component) ? component : findDefaultFocusableComponent(component);
            if (focusable != null) {
                focusable.requestFocus();
            }
        }
    }

    private static @Nullable Component findDefaultFocusableComponent(@Nullable Component component) {
        Container provider = findFocusTraversalPolicyProvider(component);
        return provider == null ? null : provider.getFocusTraversalPolicy().getDefaultComponent(provider);
    }

    private static @Nullable Container findFocusTraversalPolicyProvider(@Nullable Component component) {
        Container container = component == null || component instanceof Container ? (Container) component : component.getParent();
        while (container != null) {
            // ensure that container is focus cycle root and provides focus traversal policy
            // it means that Container.getFocusTraversalPolicy() returns non-null object
            if (container.isFocusCycleRoot() && container.isFocusTraversalPolicyProvider()) {
                return container;
            }
            container = container.getParent();
        }
        return null;
    }

    private static class BlockState {
        private int currentEventId;
        private final IdeEventQueue.BlockMode blockMode;

        private BlockState(int id, IdeEventQueue.BlockMode mode) {
            currentEventId = id;
            blockMode = mode;
        }
    }
}
