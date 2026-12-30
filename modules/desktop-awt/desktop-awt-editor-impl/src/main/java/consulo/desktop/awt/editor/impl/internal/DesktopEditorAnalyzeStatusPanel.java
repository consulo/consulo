/*
 * Copyright 2013-2020 consulo.io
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
package consulo.desktop.awt.editor.impl.internal;

import consulo.application.AllIcons;
import consulo.application.Application;
import consulo.application.PowerSaveMode;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.dumb.DumbAware;
import consulo.application.impl.internal.performance.ActivityTracker;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.codeEditor.EditorBundle;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.impl.EditorSettingsExternalizable;
import consulo.codeEditor.localize.CodeEditorLocalize;
import consulo.codeEditor.impl.internal.inspection.InspectionWidgetActions;
import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsScheme;
import consulo.component.messagebus.MessageBusConnection;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.fileEditor.event.FileEditorManagerEvent;
import consulo.fileEditor.event.FileEditorManagerListener;
import consulo.ide.impl.idea.ui.components.labels.DropDownLink;
import consulo.ide.impl.idea.ui.popup.util.PopupState;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.impl.internal.markup.*;
import consulo.localize.LocalizeValue;
import consulo.platform.Platform;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.internal.ProjectIdeFocusManager;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.JBColor;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.action.*;
import consulo.ui.ex.action.event.AnActionListener;
import consulo.ui.ex.awt.*;
import consulo.ui.ex.awt.action.CustomComponentAction;
import consulo.ui.ex.awt.event.AncestorListenerAdapter;
import consulo.ui.ex.awt.util.ComponentUtil;
import consulo.ui.ex.awt.util.MergingUpdateQueue;
import consulo.ui.ex.awt.util.Update;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.impl.internal.action.ActionRunnerAsync;
import consulo.ui.ex.internal.ActionManagerEx;
import consulo.ui.ex.popup.ComponentPopupBuilder;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.image.Image;
import consulo.ui.style.ComponentColors;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.dataholder.Key;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import kava.beans.PropertyChangeListener;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.AncestorEvent;
import javax.swing.event.AncestorListener;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.LabelUI;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * @author VISTALL
 * @since 2020-06-19
 */
public class DesktopEditorAnalyzeStatusPanel implements Disposable {
    private static class StatusButton extends JButton {
        private static final int LEFT_RIGHT_INDENT = 5;
        private static final int INTER_GROUP_OFFSET = 6;

        private final MouseListener mouseListener;
        private final PropertyChangeListener presentationPropertyListener;
        private final Presentation presentation;
        private final EditorColorsScheme colorsScheme;
        private boolean translucent;

        private final JPanel myContainerPanel;

        private StatusButton(AnAction action, Presentation presentation, String place, EditorColorsScheme colorsScheme, BooleanSupplier hasNavButtons) {
            myContainerPanel = new JPanel(new GridBagLayout());
            myContainerPanel.setOpaque(false);

            putClientProperty("JButton.buttonType", "borderless");

            add(myContainerPanel);

            this.presentation = presentation;
            this.colorsScheme = colorsScheme;

            presentationPropertyListener = l -> {
                String propName = l.getPropertyName();
                if (propName.equals(EXPANDED_STATUS.toString()) && l.getNewValue() != null) {
                    //noinspection unchecked
                    List<StatusItem> newStatus = (List<StatusItem>) l.getNewValue();
                    updateContents(newStatus);
                    translucent = false;
                    revalidate();
                    repaint();
                }
                else if (propName.equals(TRANSLUCENT_STATE.toString())) {
                    translucent = l.getNewValue() == Boolean.TRUE;
                    repaint();
                }
            };

            mouseListener = new MouseAdapter() {
                @Override
                @RequiredUIAccess
                public void mouseClicked(MouseEvent me) {
                    DataContext context = getDataContext();
                    AnActionEvent event = AnActionEvent.createFromInputEvent(
                        me,
                        place,
                        presentation,
                        context,
                        false,
                        true,
                        TargetAWT.from(me)
                    );
                    UIAccess uiAccess = UIAccess.current();
                    ActionRunnerAsync.lastUpdateAndCheckDumbAsync(action, event, false).whenCompleteAsync((enabled, throwable) -> {
                        if (!Boolean.TRUE.equals(enabled)) {
                            return;
                        }

                        if (presentation.isEnabled()) {
                            ActionManagerEx manager = ActionManagerEx.getInstanceEx();
                            manager.fireBeforeActionPerformed(action, context, event);

                            action.actionPerformed(event);

                            manager.queueActionPerformedEvent(action, context, event);
                            //ActionsCollector.getInstance().record(event.getProject(), action, event, null);

                            ActionToolbar toolbar = getActionToolbar();
                            if (toolbar != null) {
                                toolbar.updateActionsAsync();
                            }
                        }
                    }, uiAccess);
                }
            };
            updateUI();
            updateFromPresentation();
        }

        @Override
        public void addNotify() {
            super.addNotify();
            presentation.addPropertyChangeListener(presentationPropertyListener);
            addMouseListener(mouseListener);
            updateFromPresentation();
        }

        private void updateFromPresentation() {
            List<StatusItem> status = presentation.getClientProperty(EXPANDED_STATUS);
            translucent = Boolean.TRUE.equals(presentation.getClientProperty(TRANSLUCENT_STATE));
            updateContents(status == null ? List.of() : status);
            revalidate();
            repaint();
        }

        @Override
        public void removeNotify() {
            presentation.removePropertyChangeListener(presentationPropertyListener);
            removeMouseListener(mouseListener);
        }

        private DataContext getDataContext() {
            ActionToolbar actionToolbar = getActionToolbar();
            return actionToolbar != null ? actionToolbar.getToolbarDataContext() : DataManager.getInstance().getDataContext(this);
        }

        private ActionToolbar getActionToolbar() {
            return ComponentUtil.getParentOfType(ActionToolbar.class, this);
        }

        private void updateContents(List<StatusItem> status) {
            myContainerPanel.removeAll();

            setEnabled(!status.isEmpty());
            setVisible(!status.isEmpty());

            GridBag gc = new GridBag().nextLine();
            if (status.size() == 1 && status.get(0).getText().isEmpty()) {
                myContainerPanel.add(createStyledLabel(null, status.get(0).getIcon(), SwingConstants.CENTER), gc.next().weightx(1).fillCellHorizontally());
            }
            else if (status.size() > 0) {
                int leftRightOffset = JBUIScale.scale(LEFT_RIGHT_INDENT);
                myContainerPanel.add(Box.createHorizontalStrut(leftRightOffset), gc.next());

                int counter = 0;
                for (StatusItem item : status) {
                    myContainerPanel.add(createStyledLabel(item.getText().get(), item.getIcon(), SwingConstants.LEFT), gc.next().insetLeft(counter++ > 0 ? INTER_GROUP_OFFSET : 0));
                }

                myContainerPanel.add(Box.createHorizontalStrut(leftRightOffset), gc.next());
            }
        }

        private JLabel createStyledLabel(@Nullable String text, @Nullable Image icon, int alignment) {
            JLabel label = new JLabel(text, TargetAWT.to(icon), alignment) {
                @Override
                protected void paintComponent(Graphics graphics) {
                    Graphics2D g2 = (Graphics2D) graphics.create();
                    try {
                        float alpha = translucent ? 0.5f : 1.0f;
                        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                        super.paintComponent(g2);
                    }
                    finally {
                        g2.dispose();
                    }
                }

                @Override
                public void setUI(LabelUI ui) {
                    super.setUI(ui);

                    if (!Platform.current().os().isWindows()) {
                        // allow resetting the font by UI
                        Font font = getFont();
                        setFont(new FontUIResource(font.deriveFont(font.getStyle(), font.getSize() - JBUIScale.scale(2f))));
                    }
                }
            };

            label.setForeground(new JBColor(() -> ObjectUtil.notNull(TargetAWT.to(colorsScheme.getColor(ICON_TEXT_COLOR)), TargetAWT.to(ICON_TEXT_COLOR.getDefaultColorValue()))));
            label.setIconTextGap(JBUIScale.scale(1));

            return label;
        }

        @Override
        public Dimension getPreferredSize() {
            if (getComponentCount() == 0) {
                return JBUI.emptySize();
            }

            Dimension size = super.getPreferredSize();
            Insets i = getInsets();
            size.height = Math.max(getStatusIconSize() + i.top + i.bottom, size.height);
            size.width = Math.max(getStatusIconSize() + i.left + i.right, size.width);
            return size;
        }
    }

    public static class StatusComponentLayout implements LayoutManager {
        private final List<Pair<Component, String>> actionButtons = new ArrayList<>();

        @Override
        public void addLayoutComponent(String s, Component component) {
            actionButtons.add(Pair.create(component, s));
        }

        @Override
        public void removeLayoutComponent(Component component) {
            for (int i = 0; i < actionButtons.size(); i++) {
                if (component == actionButtons.get(i).getFirst()) {
                    actionButtons.remove(i);
                    break;
                }
            }
        }

        @Override
        public Dimension preferredLayoutSize(Container container) {
            Dimension size = JBUI.emptySize();

            for (Pair<Component, String> c : actionButtons) {
                if (c.getFirst().isVisible()) {
                    Dimension prefSize = c.getFirst().getPreferredSize();
                    size.height = Math.max(size.height, prefSize.height);
                }
            }

            for (Pair<Component, String> c : actionButtons) {
                if (c.getFirst().isVisible()) {
                    Dimension prefSize = c.getFirst().getPreferredSize();
                    Insets i = ((JComponent) c.getFirst()).getInsets();
                    JBInsets.removeFrom(prefSize, i);

                    if (ActionToolbar.SEPARATOR_CONSTRAINT.equals(c.getSecond())) {
                        size.width += prefSize.width + i.left + i.right;
                    }
                    else {
                        int maxBareHeight = size.height - i.top - i.bottom;
                        size.width += Math.max(prefSize.width, maxBareHeight) + i.left + i.right;
                    }
                }
            }

            if (size.width > 0 && size.height > 0) {
                JBInsets.addTo(size, container.getInsets());
            }
            return size;
        }

        @Override
        public Dimension minimumLayoutSize(Container container) {
            return preferredLayoutSize(container);
        }

        @Override
        public void layoutContainer(Container container) {
            Dimension prefSize = preferredLayoutSize(container);

            if (prefSize.width <= 0 || prefSize.height <= 0) {
                return;
            }

            Insets i = container.getInsets();
            JBInsets.removeFrom(prefSize, i);
            int offset = i.left;

            for (Pair<Component, String> c : actionButtons) {
                if (c.getFirst().isVisible()) {
                    Dimension cPrefSize = c.getFirst().getPreferredSize();

                    if (c.getFirst() instanceof StatusButton) {
                        c.getFirst().setBounds(offset, i.top, cPrefSize.width, prefSize.height);
                        offset += cPrefSize.width;
                    }
                    else {
                        Insets jcInsets = ((JComponent) c.getFirst()).getInsets();
                        JBInsets.removeFrom(cPrefSize, jcInsets);

                        if (ActionToolbar.SEPARATOR_CONSTRAINT.equals(c.getSecond())) {
                            c.getFirst().setBounds(offset, i.top, cPrefSize.width, prefSize.height);
                            offset += cPrefSize.width;
                        }
                        else {
                            int maxBareHeight = prefSize.height - jcInsets.top - jcInsets.bottom;
                            int width = Math.max(cPrefSize.width, maxBareHeight) + jcInsets.left + jcInsets.right;
                            c.getFirst().setBounds(offset, i.top, width, prefSize.height);
                            offset += width;
                        }
                    }
                }
            }
        }
    }

    private class StatusAction extends LegacyDumbAwareAction implements CustomComponentAction {
        @Override
        
        public JComponent createCustomComponent(Presentation presentation, String place) {
            return new StatusButton(this, presentation, place, myEditor.getColorsScheme(), () -> showNavigation);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            myPopupManager.showPopup(e.getInputEvent());
        }

        @Override
        public void update(AnActionEvent e) {
            Presentation presentation = e.getPresentation();

            if (analyzerStatus != null) {
                List<StatusItem> newStatus = analyzerStatus.getExpandedStatus();
                Image newIcon = analyzerStatus.getIcon();

                if (!hasAnalyzed || analyzerStatus.getAnalyzingType() != AnalyzingType.EMPTY) {
                    if (newStatus.isEmpty()) {
                        newStatus = Collections.singletonList(new StatusItem(LocalizeValue.empty(), newIcon));
                        presentation.putClientProperty(EXPANDED_STATUS, newStatus);
                    }

                    if (!Objects.equals(presentation.getClientProperty(EXPANDED_STATUS), newStatus)) {
                        presentation.putClientProperty(EXPANDED_STATUS, newStatus);
                    }

                    presentation.putClientProperty(TRANSLUCENT_STATE, analyzerStatus.getAnalyzingType() != AnalyzingType.COMPLETE);
                }
                else {
                    presentation.putClientProperty(TRANSLUCENT_STATE, true);
                }
            }
            else {
                presentation.putClientProperty(EXPANDED_STATUS, Collections.emptyList());
            }
        }
    }

    private class InspectionPopupManager {
        private final JPanel myContent = new JPanel(new GridBagLayout());
        private final ComponentPopupBuilder myPopupBuilder;
        private final Map<String, JProgressBar> myProgressBarMap = new HashMap<>();
        private final AncestorListener myAncestorListener;
        private final JBPopupListener myPopupListener;
        private final PopupState myPopupState = new PopupState();

        private JBPopup myPopup;

        private InspectionPopupManager() {
            myContent.setOpaque(true);
            myContent.setBackground(UIUtil.getToolTipBackground());

            myPopupBuilder = JBPopupFactory.getInstance().createComponentPopupBuilder(myContent, null)
                .setCancelOnClickOutside(true)
                .setCancelCallback(() -> analyzerStatus == null || analyzerStatus.getController().canClosePopup());

            myAncestorListener = new AncestorListenerAdapter() {
                @Override
                public void ancestorMoved(AncestorEvent event) {
                    hidePopup();
                }
            };

            myPopupListener = new JBPopupListener() {
                @Override
                public void onClosed(LightweightWindowEvent event) {
                    if (analyzerStatus != null) {
                        analyzerStatus.getController().onClosePopup();
                    }
                    myEditor.getComponent().removeAncestorListener(myAncestorListener);
                }
            };
        }

        private void showPopup(InputEvent event) {
            showPopup(event, (size) -> {
                JComponent owner = (JComponent) event.getComponent();
                return new RelativePoint(owner, new Point(owner.getWidth() - owner.getInsets().right + JBUIScale.scale(DELTA_X) - size.width, owner.getHeight() + JBUIScale.scale(DELTA_Y)));
            });
        }

        private void showPopup(InputEvent event, Function<Dimension, RelativePoint> pointFunction) {
            hidePopup();
            if (myPopupState.isRecentlyHidden()) {
                return; // do not show new popup
            }

            updateContentPanel(analyzerStatus.getController());

            myPopup = myPopupBuilder.createPopup();
            myPopup.addListener(myPopupListener);
            myPopup.addListener(myPopupState);
            myEditor.getComponent().addAncestorListener(myAncestorListener);

            Dimension size = myContent.getPreferredSize();
            size.width = Math.max(size.width, JBUIScale.scale(296));

            myPopup.setSize(size);

            myPopup.show(pointFunction.apply(size));
        }

        private void hidePopup() {
            if (myPopup != null && !myPopup.isDisposed()) {
                myPopup.cancel();
            }
            myPopup = null;
        }

        @RequiredUIAccess
        private void updateContentPanel(UIController controller) {
            List<PassWrapper> passes = analyzerStatus.getPasses();
            Set<String> presentableNames = ContainerUtil.map2Set(passes, PassWrapper::getPresentableName);

            if (!presentableNames.isEmpty() && myProgressBarMap.keySet().equals(presentableNames)) {
                for (PassWrapper pass : passes) {
                    myProgressBarMap.get(pass.getPresentableName()).setValue(pass.toPercent());
                }
                return;
            }
            myContent.removeAll();

            GridBag gc = new GridBag().nextLine().next()
                .anchor(GridBagConstraints.LINE_START)
                .weightx(1)
                .fillCellHorizontally()
                .insets(10, 10, 10, 0);

            boolean hasTitle = analyzerStatus.getTitle().isNotEmpty();

            if (hasTitle) {
                myContent.add(new JLabel(XmlStringUtil.wrapInHtml(analyzerStatus.getTitle().get())), gc);
            }
            else if (analyzerStatus.getDetails().isNotEmpty()) {
                myContent.add(new JLabel(XmlStringUtil.wrapInHtml(analyzerStatus.getDetails().get())), gc);
            }
            else if (analyzerStatus.getExpandedStatus().size() > 0 && analyzerStatus.getAnalyzingType() != AnalyzingType.EMPTY) {
                myContent.add(createDetailsPanel(), gc);
            }

            List<AnAction> actions = controller.getActions();
            if (!actions.isEmpty()) {
                ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("AnalyzeStatusPanel", new WrapperGroup(actions), true);
                toolbar.setTargetComponent(myContent);
                toolbar.setMiniMode(true);
                toolbar.updateActionsAsync();

                JComponent component = toolbar.getComponent();

                myContent.add(component, gc.next().anchor(GridBagConstraints.LINE_END).weightx(0).insets(10, 6, 10, 6));
            }

            myProgressBarMap.clear();
            JPanel myProgressPanel = new NonOpaquePanel(new GridBagLayout());
            GridBag progressGC = new GridBag();
            for (PassWrapper pass : passes) {
                myProgressPanel.add(new JLabel(pass.getPresentableName() + ": "), progressGC.nextLine().next().anchor(GridBagConstraints.LINE_START).weightx(0).insets(0, 10, 0, 6));

                JProgressBar pb = new JProgressBar(0, 100);
                pb.setValue(pass.toPercent());
                myProgressPanel.add(pb, progressGC.next().anchor(GridBagConstraints.LINE_START).weightx(1).fillCellHorizontally().insets(0, 0, 0, 6));
                myProgressBarMap.put(pass.getPresentableName(), pb);
            }

            myContent.add(myProgressPanel, gc.nextLine().next().anchor(GridBagConstraints.LINE_START).fillCellHorizontally().coverLine().weightx(1));

            if (hasTitle) {
                int topIndent = !myProgressBarMap.isEmpty() ? 10 : 0;
                gc.nextLine().next().anchor(GridBagConstraints.LINE_START).fillCellHorizontally().coverLine().weightx(1).insets(topIndent, 10, 10, 6);

                if (analyzerStatus.getDetails().isNotEmpty()) {
                    myContent.add(new JLabel(XmlStringUtil.wrapInHtml(analyzerStatus.getDetails().get())), gc);
                }
                else if (analyzerStatus.getExpandedStatus().size() > 0 && analyzerStatus.getAnalyzingType() != AnalyzingType.EMPTY) {
                    myContent.add(createDetailsPanel(), gc);
                }
            }

            //if (Experiments.getInstance().isFeatureEnabled("problems.view.enabled")) {
            //    JLabel openProblemsViewLabel = new TrackableLinkLabel(EditorBundle.message("iw.open.problems.view"), () -> {
            //        hidePopup();
            //        controller.openProblemsView();
            //    });
            //    myContent.add(
            //        openProblemsViewLabel,
            //        gc.nextLine().next()
            //            .anchor(GridBagConstraints.LINE_START)
            //            .fillCellHorizontally()
            //            .coverLine()
            //            .weightx(1)
            //            .insets(10, 10, 10, 0)
            //    );
            //}

            myContent.add(createLowerPanel(controller), gc.nextLine().next().anchor(GridBagConstraints.LINE_START).fillCellHorizontally().coverLine().weightx(1));
        }

        private void updateVisiblePopup() {
            if (myPopup != null && myPopup.isVisible()) {
                updateContentPanel(analyzerStatus.getController());

                updatePopupSize();
            }
        }

        private void updatePopupSize() {
            Dimension size = myContent.getPreferredSize();
            size.width = Math.max(size.width, JBUIScale.scale(296));
            myPopup.setSize(size);
        }

        
        private JComponent createDetailsPanel() {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < analyzerStatus.getExpandedStatus().size(); i++) {
                boolean last = i == analyzerStatus.getExpandedStatus().size() - 1;
                StatusItem item = analyzerStatus.getExpandedStatus().get(i);

                text.append(item.getText().get()).append(" ").append(item.getType());
                if (!last) {
                    text.append(", ");
                }
                else if (analyzerStatus.getAnalyzingType() != AnalyzingType.COMPLETE) {
                    text.append(" ").append(EditorBundle.message("iw.found.so.far.suffix"));
                }
            }

            return new JLabel(text.toString());
        }

        private JPanel createLowerPanel(UIController controller) {
            JPanel panel = new JPanel(new GridBagLayout());
            GridBag gc = new GridBag().nextLine();

            if (PowerSaveMode.isEnabled()) {
                panel.add(new TrackableLinkLabel(EditorBundle.message("iw.disable.powersave"), () -> {
                    PowerSaveMode.setEnabled(false);
                    hidePopup();
                }), gc.next().anchor(GridBagConstraints.LINE_START));
            }
            else {
                List<LanguageHighlightLevel> levels = controller.getHighlightLevels();

                Color linkColor = TargetAWT.to(ComponentColors.LINK_FOREGROUND);
                if (levels.size() == 1) {
                    JLabel highlightLabel = new JLabel(EditorBundle.message("iw.highlight.label") + " ");
                    highlightLabel.setForeground(linkColor);

                    panel.add(highlightLabel, gc.next().anchor(GridBagConstraints.LINE_START));
                    panel.add(createDropDownLink(levels.get(0), controller), gc.next());
                }
                else if (levels.size() > 1) {
                    for (LanguageHighlightLevel level : levels) {
                        JLabel highlightLabel = new JLabel(level.getLangID() + ": ");
                        highlightLabel.setForeground(linkColor);

                        panel.add(highlightLabel, gc.next().anchor(GridBagConstraints.LINE_START).gridx > 0 ? gc.insetLeft(8) : gc);
                        panel.add(createDropDownLink(level, controller), gc.next());
                    }
                }
            }
            Component component = Box.createHorizontalGlue();
            panel.add(component, gc.next().fillCellHorizontally().weightx(1.0));

            controller.fillHectorPanels(panel, gc);
            for (Component child : panel.getComponents()) {
                child.addComponentListener(new ComponentAdapter() {
                    @Override
                    public void componentShown(ComponentEvent e) {
                        // a panel can find out later that it has something to show
                        if (myPopup != null && myPopup.isVisible()) {
                            updatePopupSize();
                            myPopup.moveToFitScreen();
                        }
                    }
                });
            }

            panel.setOpaque(true);
            panel.setBorder(JBUI.Borders.empty(4, 10));
            return panel;
        }

        
        private DropDownLink<InspectionsLevel> createDropDownLink(LanguageHighlightLevel level, UIController controller) {
            return new DropDownLink<>(level.getLevel(), controller.getAvailableLevels(), inspectionsLevel -> {
                controller.setHighLightLevel(level.copy(level.getLangID(), inspectionsLevel));
                myContent.revalidate();

                updatePopupSize();

                // Update statistics
                //FeatureUsageData data = new FeatureUsageData().
                //        addProject(myEditor.getProject()).
                //        addLanguage(level.getLangID()).
                //        addData("level", inspectionsLevel.toString());
                //
                //FUCounterUsageLogger.getInstance().logEvent("inspection.widget", "highlight.level.changed", data);
            }, true);
        }
    }

    private class WrapperGroup extends DumbAwareActionGroup implements HintManager.ActionToIgnore {
        private final ActionGroup[] myActions;

        public WrapperGroup(List<? extends AnAction> actions) {
            myActions = new ActionGroup[]{new MenuAction(actions)};
        }

        
        @Override
        public AnAction[] getChildren(@Nullable AnActionEvent e) {
            return myActions;
        }
    }

    private class MenuAction extends DefaultActionGroup implements DumbAware, HintManager.ActionToIgnore {
        private MenuAction(List<? extends AnAction> actions) {
            setPopup(true);
            addAll(actions);
            add(new ToggleAction(CodeEditorLocalize.iwCompactView()) {
                @Override
                public boolean isSelected(AnActionEvent e) {
                    return !showToolbar;
                }

                @Override
                public void setSelected(AnActionEvent e, boolean state) {
                    showToolbar = !state;
                    EditorSettingsExternalizable.getInstance().setShowInspectionWidget(showToolbar);
                    updateTrafficLightVisibility();
                    //ActionsCollector.getInstance().record(e.getProject(), this, e, null);
                }

                @Override
                public void update(AnActionEvent e) {
                    super.update(e);
                    e.getPresentation().setEnabled(analyzerStatus == null || analyzerStatus.getController().enableToolbar());
                }

                @Override
                public boolean isDumbAware() {
                    return true;
                }
            });
        }

        @Override
        public boolean showBelowArrow() {
            return false;
        }

        @Override
        protected @Nullable Image getTemplateIcon() {
            return PlatformIconGroup.actionsMorevertical();
        }
    }

    private static class TrackableLinkLabel extends LinkLabel<Object> {
        private InputEvent myEvent;

        private TrackableLinkLabel(String text, Runnable action) {
            super(text, (Image) null);
            setListener((aSource, aLinkData) -> {
                action.run();
                //  ActionsCollector.getInstance().record(null, myEvent, getClass());
            }, null);
        }

        @Override
        public void doClick(InputEvent e) {
            myEvent = e;
            super.doClick(e);
        }
    }

    private static final Key<List<StatusItem>> EXPANDED_STATUS = Key.create("EXPANDED_STATUS");
    private static final Key<Boolean> TRANSLUCENT_STATE = Key.create("TRANSLUCENT_STATE");
    private static final int DELTA_X = 6;
    private static final int DELTA_Y = 6;

    private static final EditorColorKey ICON_TEXT_COLOR = EditorColorKey.createColorKey("ActionButtonImpl.iconTextForeground", TargetAWT.from(UIUtil.getContextHelpForeground()));

    private static int getStatusIconSize() {
        return JBUIScale.scale(Image.DEFAULT_ICON_SIZE);
    }

    private final DesktopEditorMarkupModelImpl myModel;

    private final DesktopEditorImpl myEditor;

    private final ActionToolbar statusToolbar;
    private boolean showToolbar = EditorSettingsExternalizable.getInstance().isShowInspectionWidget();
    private boolean trafficLightVisible = true;
    private boolean myStatusComponentInstalled;
    private final ComponentListener toolbarComponentListener;
    private Rectangle cachedToolbarBounds = new Rectangle();
    private AnalyzerStatus analyzerStatus;
    private boolean hasAnalyzed;
    private boolean isAnalyzing;
    private boolean showNavigation;
    private InspectionPopupManager myPopupManager = new InspectionPopupManager();
    private final MergingUpdateQueue myStatusUpdates;
    private int myStatusRequestId;
    private volatile boolean myDisposed;

    private DesktopEditorErrorPanel myErrorPanel;

    public DesktopEditorAnalyzeStatusPanel(DesktopEditorMarkupModelImpl model) {
        myModel = model;
        myEditor = (DesktopEditorImpl) model.getEditor();
        myStatusUpdates = new MergingUpdateQueue(getClass().getName(), 50, true, MergingUpdateQueue.ANY_COMPONENT, this);

        AnAction nextErrorAction = createAction("GotoNextError", AllIcons.Actions.FindAndShowNextMatchesSmall);
        AnAction prevErrorAction = createAction("GotoPreviousError", AllIcons.Actions.FindAndShowPrevMatchesSmall);
        class NavigateActionGroup extends DefaultActionGroup implements AnActionWithSyncUpdate {
            NavigateActionGroup() {
                super(nextErrorAction, prevErrorAction);
            }

            @Override
            public void update(AnActionEvent e) {
                e.getPresentation().setEnabledAndVisible(showNavigation);
            }
        }

        DefaultActionGroup navigateGroup = new NavigateActionGroup();

        AnAction statusAction = new StatusAction();
        DefaultActionGroup actions = new DefaultActionGroup();
        if (InspectionWidgetActions.isShownIn(myEditor)) {
            for (AnAction action : InspectionWidgetActions.create(myEditor, this)) {
                actions.add(action);
            }
        }
        actions.add(statusAction);
        actions.add(navigateGroup);
        statusToolbar = new EditorInspectionsActionToolbar(actions);

        MessageBusConnection connection = Application.get().getMessageBus().connect(this);
        connection.subscribe(AnActionListener.class, new AnActionListener() {
            @Override
            public void beforeActionPerformed(AnAction action, DataContext dataContext, AnActionEvent event) {
                if (action instanceof HintManager.ActionToIgnore) {
                    return;
                }
                myPopupManager.hidePopup();
            }
        });
        connection.subscribe(FileEditorManagerListener.class, new FileEditorManagerListener() {
            @Override
            public void selectionChanged(FileEditorManagerEvent event) {
                if (myModel.isErrorStripeVisible()) {
                    showToolbar = EditorSettingsExternalizable.getInstance().isShowInspectionWidget()
                        && (analyzerStatus == null || analyzerStatus.getController().enableToolbar());

                    updateTrafficLightVisibility();
                }
            }
        });

        statusToolbar.setMiniMode(true);
        toolbarComponentListener = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                Component toolbar = event.getComponent();
                if (toolbar.getWidth() > 0 && toolbar.getHeight() > 0) {
                    updateTrafficLightVisibility();
                }
            }
        };

    }

    public void updateUI() {
        // an embedded editor has no status at all, unless its error stripe is turned on
        if (InspectionWidgetActions.isShownIn(myEditor) || myModel.isErrorStripeVisible()) {
            installStatusComponent();
        }
    }

    private void installStatusComponent() {
        if (myStatusComponentInstalled) {
            return;
        }
        myStatusComponentInstalled = true;

        JComponent toolbarComponent = statusToolbar.getComponent();
        toolbarComponent.addComponentListener(toolbarComponentListener);
        toolbarComponent.setBorder(JBUI.Borders.empty(2));

        // Placeholder to prevent the top of scroll bar from jumping while an analysis is running
        DesktopEditorFloatPanel statusPanel = new DesktopEditorFloatPanel() {
            @Override
            public Color getBackground() {
                return TargetAWT.to(myEditor.getBackgroundColor());
            }

            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                if (trafficLightVisible) {
                    size.height = Math.max(size.height, getStatusIconSize());
                }
                return size;
            }

            @Override
            public void paint(Graphics g) {
                if (hasVisibleContent(toolbarComponent)) {
                    super.paint(g);
                }
            }
        };
        statusPanel.setLayout(new BoxLayout(statusPanel, BoxLayout.X_AXIS));
        statusPanel.add(toolbarComponent);

        statusToolbar.setTargetComponent(myEditor.getContentComponent());

        myEditor.setStatusComponent(statusPanel);
    }

    private static boolean hasVisibleContent(JComponent toolbarComponent) {
        if (!toolbarComponent.isVisible()) {
            return false;
        }
        for (Component child : toolbarComponent.getComponents()) {
            if (child.isVisible()) {
                return true;
            }
        }
        return false;
    }

    public void setErrorPanel(@Nullable DesktopEditorErrorPanel errorPanel) {
        myErrorPanel = errorPanel;
    }

    private AnAction createAction(String id, Image icon) {
        AnAction delegate = ActionManager.getInstance().getAction(id);
        AnAction result = new DumbAwareAction(delegate.getTemplatePresentation().getTextValue(), LocalizeValue.empty(), icon) {
            @RequiredUIAccess
            @Override
            public void actionPerformed(AnActionEvent e) {
                IdeFocusManager focusManager = ProjectIdeFocusManager.getInstance(myEditor.getProject());

                AnActionEvent delegateEvent = AnActionEvent.createFromAnAction(delegate, e.getInputEvent(), ActionPlaces.EDITOR_INSPECTIONS_TOOLBAR, myEditor.getDataContext());

                if (focusManager.getFocusOwner() != myEditor.getContentComponent()) {
                    focusManager.requestFocus(myEditor.getContentComponent(), true).doWhenDone(() -> {
                        delegate.actionPerformed(delegateEvent);
                    });
                }
                else {
                    delegate.actionPerformed(delegateEvent);
                }
            }
        };

        result.copyShortcutFrom(delegate);
        return result;
    }

    private void updateTrafficLightVisibility() {
        myStatusUpdates.queue(Update.create("visibility", this::doUpdateTrafficLightVisibility));
    }

    private void doUpdateTrafficLightVisibility() {
        if (trafficLightVisible) {
            statusToolbar.updateActionsAsync();

            if (showToolbar && myEditor.myView != null) {
                VisualPosition pos = myEditor.getCaretModel().getPrimaryCaret().getVisualPosition();
                Point point = myEditor.visualPositionToXY(pos);
                point = SwingUtilities.convertPoint(myEditor.getContentComponent(), point, myEditor.getScrollPane());

                JComponent stComponent = statusToolbar.getComponent();
                if (stComponent.isVisible()) {
                    Rectangle bounds = SwingUtilities.convertRectangle(stComponent, stComponent.getBounds(), myEditor.getScrollPane());

                    if (!bounds.isEmpty() && bounds.contains(point)) {
                        cachedToolbarBounds = bounds;
                        stComponent.setVisible(false);
                        setSmallIconVisible(true);
                    }
                }
                else if (!cachedToolbarBounds.contains(point)) {
                    stComponent.setVisible(true);
                    setSmallIconVisible(false);
                }
            }
            else {
                statusToolbar.getComponent().setVisible(false);
                setSmallIconVisible(true);
            }
        }
        else {
            statusToolbar.getComponent().setVisible(false);
            setSmallIconVisible(false);
        }
    }

    private void setSmallIconVisible(boolean visible) {
        if (myErrorPanel != null) {
            myErrorPanel.setSmallIconVisible(visible);
        }
    }

    public void repaintTrafficLightIcon() {
        ErrorStripeRenderer errorStripeRenderer = myModel.getErrorStripeRenderer();

        if (errorStripeRenderer == null) {
            return;
        }

        myStatusUpdates.queue(Update.create("icon", () -> updateTrafficLightIcon(errorStripeRenderer)));
    }

    /**
     * The status reads PSI and plugin code, so it is computed in the background under a read lock and only applied here.
     * Computing it on the UI thread waits for the read lock while the write thread runs, and freezes the UI.
     */
    @RequiredUIAccess
    private void updateTrafficLightIcon(ErrorStripeRenderer errorStripeRenderer) {
        Project project = myEditor.getProject();
        CoroutineScope scope = CoroutineScope.of(project != null ? project.coroutineContext() : Application.get().coroutineContext());
        // the application context has no UIAccess for the UI step
        scope.putCopyableUserData(UIAccess.KEY, UIAccess.current());

        int requestId = ++myStatusRequestId;
        Coroutine
            .first(ReadLock.<Void, AnalyzerStatus>apply(ignored -> errorStripeRenderer.getStatus(myEditor)))
            .then(UIAction.<AnalyzerStatus, Void>apply(newStatus -> {
                // a later request supersedes this one, a disposed editor shows nothing anymore
                if (myDisposed || requestId != myStatusRequestId) {
                    return null;
                }
                if (!AnalyzerStatus.equals(newStatus, analyzerStatus)) {
                    changeStatus(newStatus);
                }
                if (myErrorPanel != null) {
                    myErrorPanel.repaint();
                }
                return null;
            }))
            .runAsync(scope, null);
    }

    public void setTrafficLightIconVisible(boolean value) {
        if (value) {
            installStatusComponent();
        }
        if (value != trafficLightVisible) {
            trafficLightVisible = value;
            updateTrafficLightVisibility();
        }
    }

    private void changeStatus(AnalyzerStatus newStatus) {
        boolean resetAnalyzingStatus = analyzerStatus != null && analyzerStatus.isTextStatus() && analyzerStatus.getAnalyzingType() == AnalyzingType.COMPLETE;
        analyzerStatus = newStatus;
        //smallIconLabel.setIcon(analyzerStatus.getIcon());

        if (showToolbar != analyzerStatus.getController().enableToolbar()) {
            showToolbar = EditorSettingsExternalizable.getInstance().isShowInspectionWidget() && analyzerStatus.getController().enableToolbar();
            updateTrafficLightVisibility();
        }

        boolean analyzing = analyzerStatus.getAnalyzingType() != AnalyzingType.COMPLETE;
        hasAnalyzed = !resetAnalyzingStatus && (hasAnalyzed || (isAnalyzing && !analyzing));
        isAnalyzing = analyzing;

        if (analyzerStatus.getAnalyzingType() != AnalyzingType.EMPTY) {
            showNavigation = analyzerStatus.isShowNavigation();
        }

        myPopupManager.updateVisiblePopup();
        ActivityTracker.getInstance().inc();
    }

    public void showStatusPopup(InputEvent e, Function<Dimension, RelativePoint> function) {
        myPopupManager.showPopup(e, function);
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }
}
