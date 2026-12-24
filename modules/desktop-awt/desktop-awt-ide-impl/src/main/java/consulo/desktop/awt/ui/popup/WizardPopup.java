// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.desktop.awt.ui.popup;

import consulo.application.util.registry.Registry;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposer;
import consulo.desktop.awt.ui.popup.async.AsyncPopupImpl;
import consulo.desktop.awt.ui.popup.list.ListPopupImpl;
import consulo.desktop.awt.ui.popup.tree.TreePopupImpl;
import consulo.desktop.awt.ui.popup.util.MnemonicsSearch;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.AWTConstants;
import consulo.ui.ex.awt.ScrollPaneFactory;
import consulo.ui.ex.awt.speedSearch.ElementFilter;
import consulo.ui.ex.awt.speedSearch.SpeedSearch;
import consulo.ui.ex.awt.util.ScreenUtil;
import consulo.ui.ex.awt.util.TimerUtil;
import consulo.ui.ex.popup.*;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.function.BiPredicate;

public abstract class WizardPopup extends AbstractPopup implements ActionListener, ElementFilter {
    private static final Logger LOG = Logger.getInstance(WizardPopup.class);

    private static final Dimension MAX_SIZE = new Dimension(Integer.MAX_VALUE, 600);

    protected static final int STEP_X_PADDING = 2;

    private final WizardPopup myParent;

    protected final PopupStep<Object> myStep;
    protected WizardPopup myChild;

    private final Timer myAutoSelectionTimer =
        TimerUtil.createNamedTimer("Wizard auto-selection", Registry.intValue("ide.popup.auto.delay", 500), this);

    private final MnemonicsSearch myMnemonicsSearch;
    private Object myParentValue;

    private Point myLastOwnerPoint;
    private Window myOwnerWindow;
    private MyComponentAdapter myOwnerListener;

    private final ActionMap myActionMap = new ActionMap();
    private final InputMap myInputMap = new InputMap();

    protected BiPredicate<Object, Boolean> myCustomFilter = (o, aBoolean) -> true;

    /**
     * @deprecated use {@link #WizardPopup(Project, JBPopup, PopupStep)}
     */
    @Deprecated
    public WizardPopup(PopupStep<Object> aStep) {
        this(DataManager.getInstance().getDataContext().getData(Project.KEY), null, aStep);
    }

    public WizardPopup(@Nullable Project project, @Nullable JBPopup aParent, PopupStep<Object> aStep) {
        this(project, aParent, aStep, true);
    }

    public WizardPopup(@Nullable Project project, @Nullable JBPopup aParent, PopupStep<Object> aStep, boolean forceHeavyPopup) {
        myParent = (WizardPopup) aParent;
        myStep = aStep;

        mySpeedSearch.setEnabled(myStep.isSpeedSearchEnabled());

        JComponent content = createContent();

        JScrollPane scrollPane = createScrollPane(content);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.getHorizontalScrollBar().setBorder(null);

        scrollPane.getActionMap().get("unitScrollLeft").setEnabled(false);
        scrollPane.getActionMap().get("unitScrollRight").setEnabled(false);

        scrollPane.setBorder(null);

        init(
            project,
            scrollPane,
            getPreferredFocusableComponent(),
            true,
            true,
            true,
            null,
            isResizable(),
            aStep.getTitle(),
            null,
            true,
            null,
            false,
            null,
            null,
            false,
            null,
            true,
            false,
            true,
            null,
            0f,
            null,
            true,
            false,
            new Component[0],
            null,
            SwingConstants.LEFT,
            true,
            List.of(),
            null,
            false,
            true,
            true,
            null,
            true,
            null,
            List.of(),
            List.of()
        );

        setForcedHeavyweight(forceHeavyPopup);

        registerAction("disposeAll", KeyEvent.VK_ESCAPE, InputEvent.SHIFT_MASK, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (mySpeedSearch.isHoldingFilter()) {
                    mySpeedSearch.reset();
                }
                else {
                    disposeAll();
                }
            }
        });

        AbstractAction goBackAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                goBack();
            }
        };

        registerAction("goBack3", KeyEvent.VK_ESCAPE, 0, goBackAction);

        myMnemonicsSearch = new MnemonicsSearch(this) {
            @Override
            protected void select(Object value) {
                onSelectByMnemonic(value);
            }
        };
    }

    
    protected JScrollPane createScrollPane(JComponent content) {
        return ScrollPaneFactory.createScrollPane(content);
    }

    private void disposeAll() {
        WizardPopup root = PopupDispatcher.getActiveRoot();
        disposeAllParents(null);
        root.getStep().canceled();
    }

    public void goBack() {
        if (mySpeedSearch.isHoldingFilter()) {
            mySpeedSearch.reset();
            return;
        }

        if (myParent != null) {
            myParent.disposeChildren();
        }
        else {
            disposeAll();
        }
    }

    protected abstract JComponent createContent();

    @RequiredUIAccess
    @Override
    public void dispose() {
        myAutoSelectionTimer.stop();

        super.dispose();

        PopupDispatcher.unsetShowing(this);
        PopupDispatcher.clearRootIfNeeded(this);

        if (myOwnerWindow != null && myOwnerListener != null) {
            myOwnerWindow.removeComponentListener(myOwnerListener);
        }

        if (myParent != null) {
            myParent.childDisposed();
        }
    }

    /**
     * A step opened from this one is gone, whichever way it was closed. The rest of the popup may be on its way out
     * as well.
     */
    protected void childDisposed() {
    }

    public void disposeChildren() {
        if (myChild != null) {
            myChild.disposeChildren();
            Disposer.dispose(myChild);
            myChild = null;
        }
    }

    @RequiredUIAccess
    @Override
    public void show(Component owner, int aScreenX, int aScreenY, boolean considerForcedXY) {
        LOG.assertTrue(!isDisposed());

        Rectangle targetBounds = new Rectangle(new Point(aScreenX, aScreenY), getContent().getPreferredSize());

        if (getParent() != null) {
            Rectangle parentBounds = getParent().getBounds();
            parentBounds.x += STEP_X_PADDING;
            parentBounds.width -= STEP_X_PADDING * 2;
            ScreenUtil.moveToFit(targetBounds, ScreenUtil.getScreenRectangle(parentBounds.x + parentBounds.width / 2, parentBounds.y + parentBounds.height / 2), null);
            if (parentBounds.intersects(targetBounds)) {
                targetBounds.x = getParent().getBounds().x - targetBounds.width - STEP_X_PADDING;
            }
        }
        else {
            ScreenUtil.moveToFit(targetBounds, ScreenUtil.getScreenRectangle(aScreenX + 1, aScreenY + 1), null);
        }

        if (getParent() == null) {
            PopupDispatcher.setActiveRoot(this);
        }
        else {
            PopupDispatcher.setShowing(this);
        }

        LOG.assertTrue(!isDisposed(), "Disposed popup, parent=" + getParent());
        super.show(owner, targetBounds.x, targetBounds.y, true);
    }

    @Override
    protected void afterShow() {
        super.afterShow();
        registerAutoMove();
    }

    private void registerAutoMove() {
        if (myOwner != null) {
            myOwnerWindow = SwingUtilities.getWindowAncestor(myOwner);
            if (myOwnerWindow != null) {
                myLastOwnerPoint = myOwnerWindow.getLocationOnScreen();
                myOwnerListener = new MyComponentAdapter();
                myOwnerWindow.addComponentListener(myOwnerListener);
            }
        }
    }

    private void processParentWindowMoved() {
        if (isDisposed()) {
            return;
        }

        Point newOwnerPoint = myOwnerWindow.getLocationOnScreen();

        int deltaX = myLastOwnerPoint.x - newOwnerPoint.x;
        int deltaY = myLastOwnerPoint.y - newOwnerPoint.y;

        myLastOwnerPoint = newOwnerPoint;

        Window wnd = SwingUtilities.getWindowAncestor(getContent());
        Point current = wnd.getLocationOnScreen();

        setLocation(new Point(current.x - deltaX, current.y - deltaY));
    }

    protected abstract JComponent getPreferredFocusableComponent();

    @Override
    public void cancel(InputEvent e) {
        super.cancel(e);
        disposeChildren();
        Disposer.dispose(this);
        getStep().canceled();
    }

    @Override
    public boolean isCancelKeyEnabled() {
        return super.isCancelKeyEnabled() && !mySpeedSearch.isHoldingFilter();
    }

    protected void disposeAllParents(InputEvent e) {
        myDisposeEvent = e;
        Disposer.dispose(this);
        if (myParent != null) {
            myParent.disposeAllParents(null);
        }
    }

    @Override
    public final void registerAction(String aActionName, int aKeyCode, @AWTConstants.InputEventMask int aModifier, Action aAction) {
        myInputMap.put(KeyStroke.getKeyStroke(aKeyCode, aModifier), aActionName);
        myActionMap.put(aActionName, aAction);
    }

    protected String getActionForKeyStroke(KeyStroke keyStroke) {
        return (String) myInputMap.get(keyStroke);
    }

    @Override
    public void registerAction(String aActionName, KeyStroke keyStroke, Action aAction) {
        myInputMap.put(keyStroke, aActionName);
        myActionMap.put(aActionName, aAction);
    }

    protected abstract InputMap getInputMap();

    protected abstract ActionMap getActionMap();

    public final void setParentValue(Object parentValue) {
        myParentValue = parentValue;
    }

    @Override
    
    protected MyContentPanel createContentPanel(boolean resizable, Border border, boolean isToDrawMacCorner) {
        return new MyContainer(border);
    }

    protected boolean isResizable() {
        return false;
    }

    private static class MyContainer extends MyContentPanel {
        private MyContainer(Border border) {
            super(border);
            setOpaque(true);
            setFocusCycleRoot(true);
        }

        @Override
        public Dimension getPreferredSize() {
            if (isPreferredSizeSet()) {
                return super.getPreferredSize();
            }
            Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            Point p = null;
            if (focusOwner != null && focusOwner.isShowing()) {
                p = focusOwner.getLocationOnScreen();
            }

            return computeNotBiggerDimension(super.getPreferredSize().getSize(), p);
        }

        private Dimension computeNotBiggerDimension(Dimension ofContent, Point locationOnScreen) {
            int resultHeight;
            if (locationOnScreen == null) {
                resultHeight = ofContent.height > MAX_SIZE.height + 50 ? MAX_SIZE.height : ofContent.height;
            }
            else {
                Rectangle r = ScreenUtil.getScreenRectangle(locationOnScreen);
                resultHeight = Math.min(ofContent.height, r.height - (r.height / 4));
            }

            int resultWidth = Math.min(ofContent.width, MAX_SIZE.width);

            if (ofContent.height > resultHeight) {
                resultWidth += ScrollPaneFactory.createScrollPane().getVerticalScrollBar().getPreferredSize().getWidth();
            }

            return new Dimension(resultWidth, resultHeight);
        }
    }

    public WizardPopup getParent() {
        return myParent;
    }

    public PopupStep getStep() {
        return myStep;
    }

    public final boolean dispatch(KeyEvent event) {
        if (event.getID() != KeyEvent.KEY_PRESSED && event.getID() != KeyEvent.KEY_RELEASED && event.getID() != KeyEvent.KEY_TYPED) {
            // do not dispatch these events to Swing
            event.consume();
            return true;
        }

        if ((event.getID() == KeyEvent.KEY_PRESSED || event.getID() == KeyEvent.KEY_RELEASED) && processKeyListeners(event)) {
            event.consume();
            return true;
        }

        if (event.getID() == KeyEvent.KEY_PRESSED) {
            KeyStroke stroke = KeyStroke.getKeyStroke(event.getKeyCode(), event.getModifiers(), false);
            if (proceedKeyEvent(event, stroke)) {
                return true;
            }
        }

        if (event.getID() == KeyEvent.KEY_RELEASED) {
            KeyStroke stroke = KeyStroke.getKeyStroke(event.getKeyCode(), event.getModifiers(), true);
            return proceedKeyEvent(event, stroke);
        }

        myMnemonicsSearch.processKeyEvent(event);
        mySpeedSearch.processKeyEvent(event);

        if (event.isConsumed()) {
            return true;
        }
        process(event);
        return event.isConsumed();
    }

    private boolean proceedKeyEvent(KeyEvent event, KeyStroke stroke) {
        if (myInputMap.get(stroke) != null) {
            Action action = myActionMap.get(myInputMap.get(stroke));
            if (action != null && action.isEnabled()) {
                action.actionPerformed(new ActionEvent(getContent(), event.getID(), "", event.getWhen(), event.getModifiers()));
                event.consume();
                return true;
            }
        }
        return false;
    }

    protected boolean processKeyListeners(KeyEvent event) {
        return false;
    }

    protected void process(KeyEvent aEvent) {

    }

    public Rectangle getBounds() {
        return new Rectangle(getContent().getLocationOnScreen(), getContent().getSize());
    }

    @SuppressWarnings("unchecked")
    protected WizardPopup createPopup(WizardPopup parent, PopupStep step, Object parentValue) {
        if (step instanceof AsyncPopupStep asyncPopupStep) {
            return new AsyncPopupImpl(getProject(), parent, asyncPopupStep, parentValue);
        }
        if (step instanceof ListPopupStep listPopupStep) {
            return new ListPopupImpl(getProject(), parent, listPopupStep, parentValue);
        }
        else if (step instanceof TreePopupStep treePopupStep) {
            return new TreePopupImpl(getProject(), parent, treePopupStep, parentValue);
        }
        else {
            throw new IllegalArgumentException(step.getClass().toString());
        }
    }

    @Override
    public final void actionPerformed(ActionEvent e) {
        myAutoSelectionTimer.stop();
        if (getStep().isAutoSelectionEnabled()) {
            onAutoSelectionTimer();
        }
    }

    protected final void restartTimer() {
        if (!myAutoSelectionTimer.isRunning()) {
            myAutoSelectionTimer.start();
        }
        else {
            myAutoSelectionTimer.restart();
        }
    }

    protected final void stopTimer() {
        myAutoSelectionTimer.stop();
    }

    protected void onAutoSelectionTimer() {

    }

    @Override
    public boolean shouldBeShowing(Object value) {
        if (!shouldBeShowingImpl(value)) {
            return false;
        }
        return myCustomFilter.test(value, mySpeedSearch.isHoldingFilter());
    }

    private boolean shouldBeShowingImpl(Object value) {
        if (!myStep.isSpeedSearchEnabled()) {
            return true;
        }
        SpeedSearchFilter<Object> filter = myStep.getSpeedSearchFilter();
        if (filter == null) {
            return true;
        }
        if (!filter.canBeHidden(value)) {
            return true;
        }
        if (!mySpeedSearch.isHoldingFilter()) {
            return true;
        }
        String text = filter.getIndexedString(value);
        return mySpeedSearch.shouldBeShowing(text);
    }

    public SpeedSearch getSpeedSearch() {
        return mySpeedSearch;
    }

    protected void onSelectByMnemonic(Object value) {

    }

    public abstract void onChildSelectedFor(Object value);

    protected final void notifyParentOnChildSelection() {
        if (myParent == null || myParentValue == null) {
            return;
        }
        myParent.onChildSelectedFor(myParentValue);
    }

    private class MyComponentAdapter extends ComponentAdapter {
        @Override
        public void componentMoved(ComponentEvent e) {
            processParentWindowMoved();
        }
    }

    @Override
    public final void setFinalRunnable(Runnable runnable) {
        if (getParent() == null) {
            super.setFinalRunnable(runnable);
        }
        else {
            getParent().setFinalRunnable(runnable);
        }
    }

    @Override
    public void setOk(boolean ok) {
        if (getParent() == null) {
            super.setOk(ok);
        }
        else {
            getParent().setOk(ok);
        }
    }
}
