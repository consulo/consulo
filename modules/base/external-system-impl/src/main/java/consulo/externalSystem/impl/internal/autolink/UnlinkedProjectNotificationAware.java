// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.externalSystem.impl.internal.autolink;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.externalSystem.autoimport.ExternalSystemProjectId;
import consulo.externalSystem.localize.ExternalSystemLocalize;
import consulo.externalSystem.model.ProjectSystemId;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ui.notification.Notification;
import consulo.project.ui.notification.NotificationGroup;
import consulo.project.ui.notification.NotificationService;
import consulo.project.ui.notification.NotificationType;
import consulo.localize.LocalizeValue;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jetbrains.annotations.TestOnly;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
@State(name = "UnlinkedProjectNotification", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class UnlinkedProjectNotificationAware implements PersistentStateComponent<UnlinkedProjectNotificationAware.NotificationState> {
    public static class NotificationState {
        public Set<String> disabledNotifications = new LinkedHashSet<>();
    }

    static final NotificationGroup NOTIFICATION_GROUP =
        NotificationGroup.balloonGroup("External System Auto-Link Notification Group", LocalizeValue.localizeTODO("External System Auto-Link"));

    private static final Logger LOG = Logger.getInstance("#consulo.externalSystem.autolink");

    private static final String UNLINKED_NOTIFICATION_ID = "external.system.autolink.unlinked.project.notification";

    private final Project myProject;
    private final NotificationService myNotificationService;

    private final Set<String> myDisabledNotifications = ConcurrentHashMap.newKeySet();

    private final Map<ExternalSystemProjectId, Notification> myNotifiedNotifications = new ConcurrentHashMap<>();

    @Inject
    public UnlinkedProjectNotificationAware(Project project, NotificationService notificationService) {
        myProject = project;
        myNotificationService = notificationService;
    }

    public static UnlinkedProjectNotificationAware getInstance(Project project) {
        return project.getInstance(UnlinkedProjectNotificationAware.class);
    }

    public static void enableNotifications(Project project, ProjectSystemId systemId) {
        getInstance(project).myDisabledNotifications.remove(systemId.getId());
    }

    public void notificationNotify(ExternalSystemProjectId projectId, Runnable callback) {
        if (myDisabledNotifications.contains(projectId.getSystemId().getId())) {
            LOG.debug(projectId + ": notification has been disabled");
            return;
        }
        if (myNotifiedNotifications.containsKey(projectId)) {
            LOG.debug(projectId + ": notification has been already notified");
            return;
        }

        LocalizeValue systemName = projectId.getSystemId().getReadableName();
        myNotifiedNotifications.computeIfAbsent(projectId, id -> {
            Notification notification = myNotificationService.newInfo(NOTIFICATION_GROUP)
                .content(ExternalSystemLocalize.unlinkedProjectNotificationTitle(systemName))
                .displayId(UNLINKED_NOTIFICATION_ID)
                .suggestion()
                .addClosingAction(ExternalSystemLocalize.unlinkedProjectNotificationLoadAction(systemName), callback)
                .addClosingAction(ExternalSystemLocalize.unlinkedProjectNotificationSkipAction(), () -> disableNotification(id))
                .whenExpired(() -> {
                    myNotifiedNotifications.remove(id);
                    LOG.debug(id + ": notification is expired");
                })
                .create();
            notification.notify(myProject);
            LOG.debug(id + ": notification is notified");
            return notification;
        });
    }

    private void disableNotification(ExternalSystemProjectId projectId) {
        myDisabledNotifications.add(projectId.getSystemId().getId());
        LOG.debug(projectId + ": notification is disabled");
    }

    public void notificationExpire(ExternalSystemProjectId projectId) {
        Notification notification = myNotifiedNotifications.remove(projectId);
        if (notification != null) {
            notification.expire();
        }
    }

    @TestOnly
    public Set<ExternalSystemProjectId> getProjectsWithNotification() {
        return myNotifiedNotifications.keySet();
    }

    @Override
    public NotificationState getState() {
        NotificationState state = new NotificationState();
        state.disabledNotifications.addAll(myDisabledNotifications);
        return state;
    }

    @Override
    public void loadState(NotificationState state) {
        myDisabledNotifications.clear();
        myDisabledNotifications.addAll(state.disabledNotifications);
    }
}
