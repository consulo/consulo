// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.remoteServer.impl.internal.configuration;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.component.util.text.UniqueNameGenerator;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.MasterDetailsConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.configurable.UnifiedMasterDetailsComponent;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.CommonLocalize;
import consulo.remoteServer.ServerType;
import consulo.remoteServer.configuration.RemoteServer;
import consulo.remoteServer.configuration.RemoteServersManager;
import consulo.remoteServer.localize.RemoteServerLocalize;
import consulo.ui.TextItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.CommonShortcuts;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

@ExtensionImpl
public class RemoteServerListConfigurable extends UnifiedMasterDetailsComponent
    implements SearchableConfigurable, ApplicationConfigurable, Configurable.NoMargin, Configurable.NoScroll {

    public static final String ID = "RemoteServers";

    private final RemoteServersManager myServersManager;
    private final @Nullable String myInitialSelectedName;
    private final List<ServerType> myDisplayedServerTypes;

    @Inject
    public RemoteServerListConfigurable(Application application, RemoteServersManager manager) {
        this(manager, application.getExtensionList(ServerType.class), null);
    }

    private RemoteServerListConfigurable(
        RemoteServersManager manager,
        List<ServerType> displayedServerTypes,
        @Nullable String initialSelectedName
    ) {
        myServersManager = manager;
        myDisplayedServerTypes = displayedServerTypes;
        myInitialSelectedName = initialSelectedName;
    }

    public static RemoteServerListConfigurable createConfigurable(ServerType<?> type) {
        return createConfigurable(type, null);
    }

    public static RemoteServerListConfigurable createConfigurable(ServerType<?> type, @Nullable String nameToSelect) {
        return new RemoteServerListConfigurable(RemoteServersManager.getInstance(), List.of(type), nameToSelect);
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EXECUTION_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return RemoteServerLocalize.configurableDisplayNameClouds();
    }

    @Override
    public String getHelpTopic() {
        String result = super.getHelpTopic();
        if (result == null && myDisplayedServerTypes.size() == 1) {
            result = myDisplayedServerTypes.getFirst().getHelpTopic();
        }
        return result != null ? result : "reference.settings.clouds";
    }

    @Override
    protected LocalizeValue getEmptySelectionText() {
        if (myDisplayedServerTypes.isEmpty()) {
            return LocalizeValue.empty();
        }
        String typeNames = StringUtil.join(myDisplayedServerTypes, serverType -> serverType.getPresentableName().get(), ", ");
        return RemoteServerLocalize.cloudsConfigureEmptySelectionString(typeNames);
    }

    @Override
    protected String getValueText(Object value) {
        return ((RemoteServerDraft) value).getName();
    }

    @Override
    protected void renderValue(Object value, TextItemPresentation presentation) {
        RemoteServerDraft draft = (RemoteServerDraft) value;
        presentation.withIcon(draft.getServer().getType().getIcon());
        presentation.append(draft.getName());
    }

    @RequiredUIAccess
    @Override
    protected MasterDetailsConfigurable<?> createConfigurable(Object value) {
        return new SingleRemoteServerConfigurable((RemoteServerDraft) value, () -> refreshValue(value));
    }

    @RequiredUIAccess
    @Override
    protected void loadTree() {
        for (RemoteServer<?> server : getServers()) {
            addValue(null, new RemoteServerDraft(server, false));
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        super.reset();
        if (myInitialSelectedName != null) {
            refreshTree(findValue(value -> ((RemoteServerDraft) value).getName().equals(myInitialSelectedName)));
        }
    }

    private List<RemoteServer<?>> getServers() {
        List<RemoteServer<?>> servers = new ArrayList<>();
        for (RemoteServer<?> server : myServersManager.getServers()) {
            if (myDisplayedServerTypes.contains(server.getType())) {
                servers.add(server);
            }
        }
        return servers;
    }

    private List<RemoteServerDraft> getDrafts() {
        List<RemoteServerDraft> drafts = new ArrayList<>();
        for (Object value : getChildren(null)) {
            drafts.add((RemoteServerDraft) value);
        }
        return drafts;
    }

    /**
     * Adds a server which is stored on apply, and selects it.
     */
    @RequiredUIAccess
    public void addServer(RemoteServer<?> server) {
        RemoteServerDraft draft = new RemoteServerDraft(server, true);
        addValue(null, draft);
        refreshTree(draft);
    }

    @RequiredUIAccess
    public void selectServer(RemoteServer<?> server) {
        refreshTree(findValue(value -> ((RemoteServerDraft) value).getServer() == server));
    }

    @Override
    public @Nullable Runnable enableSearch(String option) {
        return () -> select(findValue(value -> StringUtil.containsIgnoreCase(getValueText(value), option)));
    }

    @Override
    protected boolean wasObjectStored(Object value) {
        return !((RemoteServerDraft) value).isNew();
    }

    @Override
    protected void processRemovedItems() {
        List<RemoteServer<?>> toDelete = getServers();
        for (RemoteServerDraft draft : getDrafts()) {
            toDelete.remove(draft.getServer());
        }

        for (RemoteServer<?> server : toDelete) {
            myServersManager.removeServer(server);
        }
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        for (RemoteServerDraft draft : getDrafts()) {
            if (draft.isModified()) {
                return true;
            }
        }
        return super.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        super.apply();

        for (RemoteServerDraft draft : getDrafts()) {
            boolean isNew = draft.isNew();
            draft.apply();
            if (isNew) {
                myServersManager.addServer(draft.getServer());
            }
        }
    }

    @Override
    protected List<AnAction> createActions() {
        return List.of(new AddAction(), new RemoveAction());
    }

    @RequiredUIAccess
    private void createServer(ServerType<?> serverType) {
        String name = UniqueNameGenerator.generateUniqueName(
            serverType.getPresentableName().get(),
            newName -> findValue(value -> getValueText(value).equals(newName)) == null
        );
        addServer(myServersManager.createServer(serverType, name));
    }

    private class AddAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private AddAction() {
            super(RemoteServerLocalize.groupActionAddremoteservergroupText(), LocalizeValue.empty(), PlatformIconGroup.generalAdd());
            setShortcutSet(CommonShortcuts.getInsert());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            if (myDisplayedServerTypes.size() == 1) {
                createServer(myDisplayedServerTypes.getFirst());
                return;
            }

            ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
            for (ServerType<?> serverType : myDisplayedServerTypes) {
                group.add(new DumbAwareAction(serverType.getPresentableName(), LocalizeValue.empty(), serverType.getIcon()) {
                    @RequiredUIAccess
                    @Override
                    public void actionPerformed(AnActionEvent event) {
                        createServer(serverType);
                    }
                });
            }

            JBPopupFactory.getInstance().createActionGroupPopup(
                RemoteServerLocalize.groupActionAddremoteservergroupText().get(),
                group.build(),
                e.getDataContext(),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            ).showUnderneathOf(e);
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!myDisplayedServerTypes.isEmpty());
        }
    }

    private class RemoveAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private RemoveAction() {
            super(CommonLocalize.buttonDelete(), LocalizeValue.empty(), PlatformIconGroup.generalRemove());
            setShortcutSet(CommonShortcuts.getDelete());
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            removeSelected();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!getSelectedValues().isEmpty());
        }
    }
}
