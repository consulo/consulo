/*
 * Copyright 2013-2021 consulo.io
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
package consulo.desktop.awt.ui.dialog;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.dataContext.DataManager;
import consulo.desktop.awt.ui.impl.action.toolbar.ActionButtonToolbarImpl;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Size2D;
import consulo.ui.WidthAndHeight;
import consulo.desktop.awt.ui.impl.DesktopLength;
import consulo.ui.Window;
import consulo.ui.WindowOwner;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.TitlelessDecorator;
import consulo.ui.ex.TitlelessDecoratorService;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.awt.AWTTitlelessDecorator;
import consulo.ui.ex.awt.BorderLayoutPanel;
import consulo.ui.ex.awt.CustomLineBorder;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.JBUI;
import consulo.ui.ex.awt.WholeWestDialogWrapper;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogCancelAction;
import consulo.ui.ex.dialog.action.DialogEscapeAction;
import consulo.ui.ex.impl.internal.DialogHelpButton;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.util.lang.Couple;
import consulo.ui.ex.dialog.WholeLeftDialogDescriptor;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2021-12-13
 */
@Singleton
@ServiceImpl
public class DesktopAwtDialogService implements DialogService {
    private static final Logger LOG = Logger.getInstance(DesktopAwtDialogService.class);

    private static class DialogImpl implements Dialog {
        private final DialogWrapperImpl myDialogWrapper;
        private final DialogDescriptor myDescriptor;

        private DialogValue myValue;

        public DialogImpl(DialogDescriptor descriptor) {
            myDescriptor = descriptor;
            myDialogWrapper = new DialogWrapperImpl(descriptor, this);
        }

        public DialogImpl(Project project, DialogDescriptor descriptor) {
            myDescriptor = descriptor;
            myDialogWrapper = new DialogWrapperImpl(project, descriptor, this);
        }

        public DialogImpl(java.awt.Component component, DialogDescriptor descriptor) {
            myDescriptor = descriptor;
            myDialogWrapper = new DialogWrapperImpl(component, descriptor, this);
        }

        @Override
        @RequiredUIAccess
        public CompletableFuture<DialogValue> showAsync() {
            if (myDescriptor.isModal()) {
                return myDialogWrapper.showAsync().thenApply(ignored -> myValue);
            }

            CompletableFuture<DialogValue> result = new CompletableFuture<>();
            Disposer.register(myDialogWrapper.getDisposable(), () -> {
                if (myDialogWrapper.isOK()) {
                    result.complete(myValue);
                }
                else {
                    result.completeExceptionally(new CancellationException());
                }
            });
            myDialogWrapper.show();
            return result;
        }

        @Override
        public void doOkAction(DialogValue value) {
            myValue = value;

            myDialogWrapper.close(DialogWrapper.OK_EXIT_CODE);
        }

        @Override
        public void doCancelAction() {
            myDialogWrapper.close(DialogWrapper.CANCEL_EXIT_CODE);
        }

        
        @Override
        public DialogDescriptor getDescriptor() {
            return myDescriptor;
        }

        
        @Override
        public Window getWindow() {
            return TargetAWT.from(myDialogWrapper.getWindow());
        }
    }

    private static class DialogWrapperImpl extends DialogWrapper {
        private final DialogDescriptor myDescriptor;
        private final Dialog myDialog;

        private @Nullable TitlelessDecorator myTitlelessDecorator;
        private @Nullable Dimension myOpenSize;

        protected DialogWrapperImpl(DialogDescriptor descriptor, Dialog dialog) {
            super(true);
            myDescriptor = descriptor;
            myDialog = dialog;

            initImpl();
        }

        protected DialogWrapperImpl(Project project, DialogDescriptor descriptor, Dialog dialog) {
            super(project, true);
            myDescriptor = descriptor;
            myDialog = dialog;

            initImpl();
        }

        protected DialogWrapperImpl(java.awt.Component parent, DialogDescriptor descriptor, Dialog dialog) {
            super(parent, true);
            myDescriptor = descriptor;
            myDialog = dialog;

            initImpl();
        }

        private void initImpl() {

            setTitle(myDescriptor.getTitle());
            setModal(myDescriptor.isModal());

            try {
                init();
            }
            catch (Throwable e) {
                LOG.error("Cannot build dialog: " + myDescriptor.getClass().getName(), e);
                throw e;
            }
        }

        @Override
        protected void init() {
            super.init();

            if (myTitlelessDecorator instanceof AWTTitlelessDecorator awtTitlelessDecorator) {
                awtTitlelessDecorator.install(getWindow());
            }
        }

        @Override
        @RequiredUIAccess
        protected void initRootPanel(JPanel rootPanel) {
            if (!(myDescriptor instanceof WholeLeftDialogDescriptor wholeLeft)) {
                super.initRootPanel(rootPanel);
                return;
            }

            Component left = wholeLeft.createLeftComponent(getDisposable());

            myTitlelessDecorator = TitlelessDecoratorService.getInstance().of(getRootPane());

            Dimension initialSize = getInitialSize();

            initWholeWestRootPanel(
                rootPanel,
                () -> Couple.of((JComponent) TargetAWT.to(left), createCenterPanel()),
                wholeLeft.getLeftSplitterKey(),
                WholeWestDialogWrapper.DEFAULT_SPLITTER_PROPORTION,
                initialSize == null ? null : new Size2D(initialSize.width, initialSize.height),
                myTitlelessDecorator
            );
        }

        @Override
        public @Nullable Dimension getInitialSize() {
            WidthAndHeight size = myDescriptor.getInitialSize();
            if (size == null) {
                return null;
            }

            java.awt.Component owner = getWindow();
            return new Dimension(DesktopLength.toPixels(owner, size.width()), DesktopLength.toPixels(owner, size.height()));
        }

        @Override
        protected @Nullable String getDimensionServiceKey() {
            return myDescriptor.getDimensionServiceKey();
        }

        @Override
        @RequiredUIAccess
        public void doCancelAction(AWTEvent source) {
            if (source instanceof KeyEvent || source instanceof ActionEvent) {
                cancel(new DialogEscapeAction());
            }
            else {
                cancel(new DialogCancelAction());
            }
        }

        @Override
        @RequiredUIAccess
        public void doCancelAction() {
            cancel(new DialogCancelAction());
        }

        @RequiredUIAccess
        private void cancel(DialogCancelAction action) {
            if (myDescriptor.canHandle(action, null, TargetAWT.from(getWindow()))) {
                myDescriptor.onHandleValue(action, null);

                super.doCancelAction();
            }
        }

        @Override
        protected Action[] createActions() {
            throw new UnsupportedOperationException();
        }

        @RequiredUIAccess
        @Override
        public @Nullable JComponent getPreferredFocusedComponent() {
            return (JComponent) TargetAWT.to(myDescriptor.getPreferredFocusedComponent());
        }

        @Override
        protected @Nullable JComponent createSouthPanel() {
            JPanel panel = new JPanel(new BorderLayout());
            DataManager.registerUiDataProvider(panel, sink -> {
                sink.set(Dialog.KEY, myDialog);
            });

            AnAction[] actions = myDescriptor.createActions(Platform.current().os().isMac());

            ActionGroup group = ActionGroup.newImmutableBuilder().addAll(actions).build();

            if (myDescriptor.hasHelp()) {
                panel.add(TargetAWT.to(DialogHelpButton.create(myDescriptor)), BorderLayout.WEST);
            }

            ActionToolbar toolbar = new ActionButtonToolbarImpl("DialogRightButtons",
                group,
                Application.get(),
                KeymapManager.getInstance(),
                ActionManager.getInstance(),
                DataManager.getInstance()) {
                @Override
                protected void tweakActionComponentUI(AnAction action, java.awt.Component component) {
                    super.tweakActionComponentUI(action, component);

                    if (myDescriptor.isDefaultAction(action)) {
                        getPeer().getRootPane().setDefaultButton((JButton) component);
                    }
                }
            };

            toolbar.setTargetComponent(panel);

            myDescriptor.setOkButtonStateUpdater(toolbar::updateActionsAsync);
            myDescriptor.setSizeUpdater(() -> {
                java.awt.Window window = getWindow();
                if (window != null && window.isShowing()) {
                    Dimension openSize = myOpenSize;
                    if (openSize == null) {
                        openSize = window.getSize();
                        myOpenSize = openSize;
                    }

                    Dimension preferred = window.getPreferredSize();
                    window.setMinimumSize(preferred);
                    window.setSize(Math.max(preferred.width, openSize.width), Math.max(preferred.height, openSize.height));
                    window.validate();
                }
            });

            toolbar.updateActionsAsync();

            panel.add(toolbar.getComponent(), BorderLayout.EAST);

            panel.setBorder(JBUI.Borders.empty(ourDefaultBorderInsets));

            return panel;
        }

        @Override
        public @Nullable String getHelpId() {
            return myDescriptor.getHelpId();
        }

        @Override
        protected @Nullable Border createContentPaneBorder() {
            if (!myDescriptor.hasDefaultContentBorder()) {
                return JBUI.Borders.empty();
            }
            return super.createContentPaneBorder();
        }

        @Override
        protected @Nullable JComponent createCenterPanel() {
            return (JComponent) TargetAWT.to(myDescriptor.createCenterComponent(getDisposable()));
        }
    }

    @Override
    public Dialog build(DialogDescriptor descriptor) {
        return new DialogImpl(descriptor);
    }

    @Override
    public Dialog build(Component parent, DialogDescriptor descriptor) {
        return new DialogImpl(TargetAWT.to(parent), descriptor);
    }

    
    @Override
    public Dialog build(WindowOwner windowOwner, DialogDescriptor descriptor) {
        if (windowOwner instanceof Project project) {
            return new DialogImpl(project, descriptor);
        }

        java.awt.Window window = TargetAWT.to(windowOwner.getWindow());
        return window == null ? new DialogImpl(descriptor) : new DialogImpl(window, descriptor);
    }
}
