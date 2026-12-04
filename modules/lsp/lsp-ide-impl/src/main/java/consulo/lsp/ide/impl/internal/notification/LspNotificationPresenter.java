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
import consulo.project.ui.notification.event.NotificationListener;
import consulo.project.ui.notification.event.NotificationServiceListener;
import consulo.ui.Label;
import consulo.ui.MessageSeverity;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.internal.ActionUpdateInvoker;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The notifications of the server, shown by the client the way it shows its own: the title and the text as the message,
 * and as buttons the actions of the notification which are enabled now and the links of its text. A click runs the
 * action, or tells the listener of the notification the link was followed.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@TopicImpl(ComponentScope.APPLICATION)
public class LspNotificationPresenter implements NotificationServiceListener {
    private static final Logger LOG = Logger.getInstance(LspNotificationPresenter.class);

    private static final Pattern LINK = Pattern.compile("(?is)<a\\s[^>]*?href\\s*=\\s*[\"']([^\"']*)[\"'][^>]*>(.*?)</a>");

    @Override
    public void notificationAdded(Notification notification, @Nullable Project project) {
        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null) {
            return;
        }

        // the actions tell whether they are enabled in their update, which runs in the UI
        LspUIAccess.INSTANCE.give(() -> show(prompter, notification, project));
    }

    @RequiredUIAccess
    private static void show(LspClientPrompter prompter, Notification notification, @Nullable Project project) {
        DataContext dataContext = DataContext.builder()
            .add(Notification.KEY, notification)
            .add(Project.KEY, project)
            .build();

        // the actions tell whether they are enabled in their update
        Map<AnAction, AnActionEvent> events = new LinkedHashMap<>();
        List<CompletableFuture<?>> updates = new ArrayList<>();
        for (AnAction action : notification.getActions()) {
            AnActionEvent event = AnActionEvent.createFromAnAction(action, null, ActionPlaces.NOTIFICATION, dataContext);
            events.put(action, event);
            updates.add(ActionUpdateInvoker.updateAsync(action, event).exceptionally(error -> {
                LOG.warn("The update of the action " + action + " of a notification failed", error);
                event.getPresentation().setEnabledAndVisible(false);
                return null;
            }));
        }

        CompletableFuture.allOf(updates.toArray(CompletableFuture[]::new))
            .whenComplete((ignored, error) -> LspUIAccess.INSTANCE.give(() -> show(prompter, notification, dataContext, events)));
    }

    @RequiredUIAccess
    private static void show(
        LspClientPrompter prompter,
        Notification notification,
        DataContext dataContext,
        Map<AnAction, AnActionEvent> events
    ) {
        Map<String, Runnable> buttons = new LinkedHashMap<>();
        for (Map.Entry<AnAction, AnActionEvent> entry : events.entrySet()) {
            AnAction action = entry.getKey();
            Presentation presentation = entry.getValue().getPresentation();
            if (!presentation.isEnabledAndVisible()) {
                continue;
            }
            String text = StringUtil.stripHtml(presentation.getTextValue().get(), false).replace("_", "").trim();
            if (!text.isEmpty()) {
                buttons.putIfAbsent(text, () -> perform(action, notification, dataContext));
            }
        }

        NotificationListener listener = notification.getListener();
        if (listener != null) {
            Matcher matcher = LINK.matcher(notification.getContent());
            while (matcher.find()) {
                String href = matcher.group(1);
                String text = StringUtil.stripHtml(matcher.group(2), false).trim();
                if (!text.isEmpty()) {
                    buttons.putIfAbsent(text, () -> listener.hyperlinkActivated(notification, new HyperlinkEvent(Label.create(), href)));
                }
            }
        }

        MessageSeverity severity = severity(notification.getType());
        String message = message(notification);
        if (buttons.isEmpty()) {
            prompter.showMessage(severity, message);
            return;
        }

        prompter.showNotification(severity, message, List.copyOf(buttons.keySet())).whenComplete((chosen, error) -> {
            if (error != null) {
                LOG.warn("The client did not answer a notification", error);
                return;
            }
            Runnable button = chosen == null ? null : buttons.get(chosen);
            // a notification which expired meanwhile does not act anymore - the client cannot take it back
            if (button != null && !notification.isExpired()) {
                LspUIAccess.INSTANCE.give(button);
            }
        });
    }

    @RequiredUIAccess
    private static void perform(AnAction action, Notification notification, DataContext dataContext) {
        if (notification.isExpired()) {
            return;
        }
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
