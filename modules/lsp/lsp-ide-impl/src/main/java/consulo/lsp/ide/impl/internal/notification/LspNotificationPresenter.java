/*
 * Copyright 2013-2026 consulo.io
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
package consulo.lsp.ide.impl.internal.notification;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicImpl;
import consulo.dataContext.DataContext;
import consulo.logging.Logger;
import consulo.lsp.ui.impl.internal.LspClientPrompter;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.project.Project;
import consulo.project.ui.notification.Notification;
import consulo.project.ui.notification.NotificationType;
import consulo.project.ui.notification.event.NotificationServiceListener;
import consulo.ui.MessageSeverity;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The notifications of the server, shown by the client: the title and the text as a message. Their actions become
 * buttons whose pick runs here only when {@code consulo.lsp.notification.actions} is set - for now the client only
 * informs.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@TopicImpl(ComponentScope.APPLICATION)
public class LspNotificationPresenter implements NotificationServiceListener {
    private static final Logger LOG = Logger.getInstance(LspNotificationPresenter.class);

    private static final boolean SHOW_ACTIONS = Boolean.getBoolean("consulo.lsp.notification.actions");

    @Override
    public void notificationAdded(Notification notification, @Nullable Project project) {
        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null) {
            return;
        }

        List<AnAction> actions = SHOW_ACTIONS ? notification.getActions() : List.of();
        List<String> actionTexts = new ArrayList<>(actions.size());
        for (AnAction action : actions) {
            String text = action.getTemplateText();
            if (text != null) {
                actionTexts.add(text);
            }
        }

        if (actionTexts.isEmpty()) {
            prompter.showMessage(severity(notification.getType()), message(notification));
            return;
        }

        prompter.showMessageRequest(severity(notification.getType()), message(notification), actionTexts).whenComplete((chosen, error) -> {
            if (error != null) {
                LOG.warn("The client did not answer a notification", error);
                return;
            }
            if (chosen == null || notification.isExpired()) {
                return;
            }
            for (AnAction action : actions) {
                if (chosen.equals(action.getTemplateText())) {
                    LspUIAccess.INSTANCE.give(() -> perform(action, notification, project));
                    return;
                }
            }
        });
    }

    private static void perform(AnAction action, Notification notification, @Nullable Project project) {
        DataContext dataContext = DataContext.builder()
            .add(Notification.KEY, notification)
            .add(Project.KEY, project)
            .build();
        action.actionPerformed(AnActionEvent.createFromAnAction(action, null, ActionPlaces.NOTIFICATION, dataContext));
    }

    private static String message(Notification notification) {
        String title = StringUtil.stripHtml(notification.getTitle(), true).trim();
        String content = StringUtil.stripHtml(notification.getContent(), true).trim();
        if (title.isEmpty()) {
            return content;
        }
        return content.isEmpty() ? title : title + ": " + content;
    }

    private static MessageSeverity severity(NotificationType type) {
        return switch (type) {
            case ERROR -> MessageSeverity.ERROR;
            case WARNING -> MessageSeverity.WARNING;
            default -> MessageSeverity.INFO;
        };
    }
}
