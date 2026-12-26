// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.remoteServer.impl.internal.configuration;

import consulo.configurable.ConfigurationException;
import consulo.configurable.MasterDetailsConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.remoteServer.RemoteServerConfigurable;
import consulo.remoteServer.configuration.RemoteServer;
import consulo.remoteServer.configuration.ServerConfiguration;
import consulo.remoteServer.impl.internal.util.DelayedRunner;
import consulo.remoteServer.localize.RemoteServerLocalize;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.XmlSerializerUtil;
import org.jspecify.annotations.Nullable;

class SingleRemoteServerConfigurable implements MasterDetailsConfigurable<RemoteServerDraft> {
    private final RemoteServerConfigurable myConfigurable;
    private final RemoteServerDraft myDraft;
    private final RemoteServer<?> myInnerServer;
    private final Runnable myTreeUpdater;

    private @Nullable Component myComponent;
    private @Nullable TextBox myNameBox;
    private @Nullable HtmlLabel myConnectionStatusLabel;
    private @Nullable DelayedRunner myRunner;
    private @Nullable ConnectionTester myConnectionTester;

    private boolean myInnerApplied;
    private boolean myAppliedButNeedsCheck;

    SingleRemoteServerConfigurable(RemoteServerDraft draft, Runnable treeUpdater) {
        this(draft, draft.getServer(), treeUpdater);
    }

    private <C extends ServerConfiguration> SingleRemoteServerConfigurable(
        RemoteServerDraft draft,
        RemoteServer<C> server,
        Runnable treeUpdater
    ) {
        myDraft = draft;
        myTreeUpdater = treeUpdater;

        C innerConfiguration = XmlSerializerUtil.createCopy(server.getConfiguration());
        myInnerServer = new RemoteServerImpl<>(server.getId(), "<temp inner server>", server.getType(), innerConfiguration);
        myAppliedButNeedsCheck = draft.isNew() || server.getType().canAutoDetectConfiguration();

        myConfigurable = server.getType().createServerConfigurable(innerConfiguration);
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        Component component = myComponent;
        if (component != null) {
            return component;
        }

        TextBox nameBox = TextBox.create(myDraft.getName());
        nameBox.addValueListener(event -> {
            myDraft.setName(StringUtil.notNullize(event.getValue()));
            myTreeUpdater.run();
        });
        myNameBox = nameBox;

        FormBuilder form = FormBuilder.create();
        form.addLabeled(CommonLocalize.nameLabelText(), nameBox);
        myConfigurable.fillForm(form, parentDisposable);

        VerticalLayout root = VerticalLayout.create(Space.LARGE);
        root.add(form.build());

        HtmlLabel statusLabel = HtmlLabel.create(LocalizeValue.empty());
        statusLabel.setVisible(false);
        root.add(statusLabel);
        myConnectionStatusLabel = statusLabel;

        UIAccess uiAccess = UIAccess.current();
        DelayedRunner runner = new DelayedRunner(uiAccess) {
            @RequiredUIAccess
            @Override
            protected boolean wasChanged() {
                return checkConfigurationChanged();
            }

            @RequiredUIAccess
            @Override
            protected void run() {
                setConnectionStatus(RemoteServerLocalize.cloudStatusConnecting());
                ConnectionTester tester = new ConnectionTester(uiAccess);
                myConnectionTester = tester;
                tester.testConnection();
            }
        };
        Disposer.register(parentDisposable, runner);
        myRunner = runner;
        runner.queueChangesCheck();

        myComponent = root;
        return root;
    }

    @RequiredUIAccess
    private boolean checkConfigurationChanged() {
        if (!myConfigurable.canCheckConnection()) {
            return false;
        }

        boolean modified = myConfigurable.isModified();
        if (!modified && !myAppliedButNeedsCheck) {
            return false;
        }

        myAppliedButNeedsCheck = false;
        setConnectionStatus(LocalizeValue.empty());
        myConnectionTester = null;
        if (modified) {
            try {
                myConfigurable.apply();
                myInnerApplied = true;
            }
            catch (ConfigurationException e) {
                setConnectionStatus(LocalizeValue.of(e));
            }
        }
        return true;
    }

    @RequiredUIAccess
    private void setConnectionStatus(LocalizeValue text) {
        HtmlLabel statusLabel = myConnectionStatusLabel;
        if (statusLabel != null) {
            statusLabel.setText(text);
            statusLabel.setVisible(text.isNotEmpty());
        }
    }

    @Override
    public RemoteServerDraft getEditableObject() {
        return myDraft;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LocalizeValue.of(myDraft.getName());
    }

    @Override
    public LocalizeValue getBannerSlogan() {
        return getDisplayName();
    }

    @RequiredUIAccess
    @Override
    public void updateName() {
        TextBox nameBox = myNameBox;
        if (nameBox != null) {
            nameBox.setValue(myDraft.getName(), false);
        }
    }

    @Override
    public @Nullable Image getIcon() {
        return myDraft.getServer().getType().getIcon();
    }

    @Override
    public @Nullable String getHelpTopic() {
        return myDraft.getServer().getType().getHelpTopic();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return myConfigurable.isModified() || myInnerApplied;
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        boolean uncheckedApply = myConfigurable.isModified();
        myConfigurable.apply();
        XmlSerializerUtil.copyBean(myInnerServer.getConfiguration(), myDraft.getServer().getConfiguration());
        myAppliedButNeedsCheck = uncheckedApply;
        myInnerApplied = false;
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        myConfigurable.reset();
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        DelayedRunner runner = myRunner;
        if (runner != null) {
            Disposer.dispose(runner);
        }
        myRunner = null;
        myConnectionTester = null;
        myConnectionStatusLabel = null;
        myNameBox = null;
        myComponent = null;
        myConfigurable.disposeUIResources();
    }

    private class ConnectionTester {
        private final RemoteServerConnectionTester myTester = new RemoteServerConnectionTester(myInnerServer);
        private final UIAccess myUIAccess;

        private ConnectionTester(UIAccess uiAccess) {
            myUIAccess = uiAccess;
        }

        private void testConnection() {
            myTester.testConnection(this::testFinished);
        }

        private void testFinished(boolean connected, LocalizeValue connectionStatus) {
            myUIAccess.giveIfNeed(() -> {
                if (myConnectionTester == this) {
                    setConnectionStatus(
                        connected
                            ? RemoteServerLocalize.cloudStatusConnectionSuccessful()
                            : RemoteServerLocalize.cloudStatusCannotConnect(connectionStatus)
                    );
                }
            });
        }
    }
}
