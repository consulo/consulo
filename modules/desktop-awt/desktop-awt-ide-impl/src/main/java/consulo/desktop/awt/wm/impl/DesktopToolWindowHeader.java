/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.desktop.awt.wm.impl;

import consulo.desktop.awt.ui.impl.action.DesktopActionPopupMenuImpl;
import consulo.desktop.awt.wm.impl.content.DesktopToolWindowContentUi;
import consulo.disposer.Disposable;
import consulo.ui.ex.content.event.ContentManagerEvent;
import consulo.ui.ex.content.event.ContentManagerListener;
import consulo.ui.ex.impl.internal.action.MenuItemPresentationFactory;
import consulo.ui.ex.awt.TabsUtil;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.ui.impl.internal.wm.ToolWindowManagerBase;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.event.DoubleClickListener;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolWindow.ToolWindow;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Supplier;

/**
 * @author pegov
 */
public abstract class DesktopToolWindowHeader extends JPanel implements Disposable {
    private class GearAction extends DumbAwareAction {
        private Supplier<ActionGroup> myGearProducer;

        public GearAction(Supplier<ActionGroup> gearProducer) {
            super("Options", null, PlatformIconGroup.actionsMorevertical());
            myGearProducer = gearProducer;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            InputEvent inputEvent = e.getInputEvent();
            ActionPopupMenu popupMenu = ((ActionManagerEx) ActionManager.getInstance()).createActionPopupMenu(
                DesktopToolWindowContentUi.POPUP_PLACE,
                myGearProducer.get(),
                new MenuItemPresentationFactory(true)
            );
            if (popupMenu instanceof DesktopActionPopupMenuImpl menu) {
                // the actions work with the content of the window, not with the header
                menu.setDataContextProvider(
                    ActionToolbarContexts.forSelectedContent(myContentUi.getContentManager(), myToolbar.getComponent())
                );
            }

            int x = 0;
            int y = 0;
            if (inputEvent instanceof MouseEvent mouseEvent) {
                x = mouseEvent.getX();
                y = mouseEvent.getY();
            }

            popupMenu.getComponent().show(inputEvent.getComponent(), x, y);
        }
    }

    private class HideAction extends LegacyDumbAwareAction {
        private HideAction() {
            super(UILocalize.toolWindowHideActionName(), LocalizeValue.empty(), PlatformIconGroup.generalHidetoolwindow());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            hideToolWindow();
        }

        @Override
        public final void update(AnActionEvent event) {
            event.getPresentation().setEnabled(myToolWindow.isVisible());
        }
    }

    private final ToolWindow myToolWindow;
    private final DesktopToolWindowContentUi myContentUi;

    private final DefaultActionGroup myActionGroup = new DefaultActionGroup();
    private final DefaultActionGroup myActionGroupWest = new DefaultActionGroup();

    private final ActionToolbar myToolbar;
    private ActionToolbar myToolbarWest;
    private final JPanel myWestPanel;

    @RequiredUIAccess
    public DesktopToolWindowHeader(final DesktopToolWindowImpl toolWindow, Supplier<ActionGroup> gearProducer) {
        super(new BorderLayout());

        myToolWindow = toolWindow;
        myContentUi = toolWindow.getContentUI();

        myWestPanel = new NonOpaquePanel(new HorizontalLayout(0, SwingConstants.CENTER));

        add(myWestPanel, BorderLayout.CENTER);

        myWestPanel.add(wrapAndFillVertical(toolWindow.getContentUI().getTabComponent(), 0));

        DesktopToolWindowContentUi.initMouseListeners(myWestPanel, toolWindow.getContentUI(), true);

        myToolbar = ActionManager.getInstance()
            .createActionToolbar(
                ActionPlaces.TOOLWINDOW_TITLE,
                ActionGroup.newImmutableBuilder()
                    .addAll(myActionGroup, new GearAction(gearProducer), new HideAction())
                    .build(),
                true
            );
        myToolbar.setDataContextProvider(ActionToolbarContexts.forSelectedContent(myContentUi.getContentManager(), myToolbar.getComponent()));
        myToolbar.setLayoutPolicy(ActionToolbar.NOWRAP_LAYOUT_POLICY);

        myContentUi.getContentManager().addContentManagerListener(new ContentManagerListener() {
            @Override
            @RequiredUIAccess
            public void selectionChanged(ContentManagerEvent event) {
                myToolbar.updateActionsAsync();
            }
        }, this);

        JComponent component = myToolbar.getComponent();
        component.setBorder(JBUI.Borders.empty());
        component.setOpaque(false);

        JPanel rightPanel = wrapAndFillVertical(component);
        rightPanel.setBorder(JBUI.Borders.empty(0, 3, 0, 3));

        add(rightPanel, BorderLayout.EAST);

        myWestPanel.addMouseListener(new PopupHandler() {
            @Override
            public void invokePopup(Component comp, int x, int y) {
                toolWindow.getContentUI()
                    .showContextMenu(comp, x, y, toolWindow.getPopupGroup(), toolWindow.getContentManager().getSelectedContent());
            }
        });

        myWestPanel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toolWindow.fireActivated();
            }
        });

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                if (!e.isPopupTrigger()) {
                    if (UIUtil.isCloseClick(e, MouseEvent.MOUSE_RELEASED)) {
                        if (e.isAltDown()) {
                            toolWindow.fireHidden();
                        }
                        else {
                            toolWindow.fireHiddenSide();
                        }
                    }
                    else {
                        toolWindow.fireActivated();
                    }
                }
            }
        });

        if (IslandsUI.isEnabled()) {
            setBorder(JBUI.Borders.empty(1, 4));
        }
        else {
            Border topBorder = JBUI.Borders.customLine(UIUtil.getBorderColor(), 1, 0, 0, 0);
            Border bottomBorder = JBUI.Borders.customLine(MorphColor.of(UIUtil::getPanelBackground), 0, 0, 1, 0);

            setBorder(JBUI.Borders.merge(topBorder, bottomBorder, false));
        }

        new DoubleClickListener() {
            @Override
            protected boolean onDoubleClick(MouseEvent event) {
                ToolWindowManagerBase mgr = toolWindow.getToolWindowManager();
                mgr.setMaximized(myToolWindow, !mgr.isMaximized(myToolWindow));
                return true;
            }
        }.installOn(myWestPanel);
    }

    public void setToolbarComponent(JComponent component) {
        myToolbar.setDataContextProvider(ActionToolbarContexts.forSelectedContent(myContentUi.getContentManager(), component));

        if (myToolbarWest != null) {
            myToolbarWest.setTargetComponent(component);
        }
    }

    
    public static JPanel wrapAndFillVertical(JComponent owner) {
        return wrapAndFillVertical(owner, 5);
    }

    public static JPanel wrapAndFillVertical(JComponent owner, int vGap) {
        JPanel panel = new JPanel(new VerticalFlowLayout(VerticalFlowLayout.MIDDLE, 0, JBUI.scale(vGap), false, true));
        panel.add(owner);
        panel.setOpaque(false);
        return panel;
    }

    @Override
    public void dispose() {
        removeAll();
    }

    private void initWestToolBar(JPanel westPanel) {
        myToolbarWest =
            ActionManager.getInstance().createActionToolbar(ActionPlaces.TOOLWINDOW_TITLE, new DefaultActionGroup(myActionGroupWest), true);

        myToolbarWest.setTargetComponent(this);
        myToolbarWest.setLayoutPolicy(ActionToolbar.NOWRAP_LAYOUT_POLICY);

        JComponent component = myToolbarWest.getComponent();
        component.setBorder(JBUI.Borders.empty());
        component.setOpaque(false);

        westPanel.add(wrapAndFillVertical(component));
    }

    public void setTabActions(AnAction[] actions) {
        if (myToolbarWest == null) {
            initWestToolBar(myWestPanel);
        }

        myActionGroupWest.removeAll();
        myActionGroupWest.addSeparator();
        myActionGroupWest.addAll(actions);

        if (myToolbarWest != null) {
            myToolbarWest.updateActionsAsync();
        }
    }

    public void setAdditionalTitleActions(AnAction[] actions) {
        myActionGroup.removeAll();
        myActionGroup.addAll(actions);

        if (myToolbar != null) {
            myToolbar.updateActionsAsync();
        }
    }

    protected boolean isActive() {
        return myToolWindow.isActive();
    }

    public ActionToolbar getToolbar() {
        return myToolbar;
    }

    public ActionToolbar getToolbarWest() {
        return myToolbarWest;
    }

    public boolean isPopupShowing() {
        // TODO ?
        return false;
    }

    protected abstract void hideToolWindow();

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        return new Dimension(size.width, TabsUtil.getRealTabsHeight());
    }
}
