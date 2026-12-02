package consulo.externalSystem.impl.internal.autolink;

import consulo.annotation.component.ExtensionImpl;
import consulo.project.ui.notification.NotificationGroup;
import consulo.project.ui.notification.NotificationGroupContributor;

import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 2026-12-02
 */
@ExtensionImpl
public class UnlinkedProjectNotificationGroupContributor implements NotificationGroupContributor {
    @Override
    public void contribute(Consumer<NotificationGroup> registrator) {
        registrator.accept(UnlinkedProjectNotificationAware.NOTIFICATION_GROUP);
    }
}
