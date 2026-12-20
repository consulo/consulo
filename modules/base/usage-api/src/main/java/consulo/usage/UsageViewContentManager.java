// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.usage;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationType;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.ex.content.Content;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import javax.swing.*;

/**
 * @author yole
 */
@ServiceAPI(ComponentScope.PROJECT)
public abstract class UsageViewContentManager {
    public static UsageViewContentManager getInstance(Project project) {
        return project.getInstance(UsageViewContentManager.class);
    }

    
    public abstract Content addContent(
        String contentName,
        boolean reusable,
        JComponent component,
        boolean toOpenInNewTab,
        boolean isLockable
    );

    
    public abstract Content addContent(
        String contentName,
        String tabName,
        String toolwindowTitle,
        boolean reusable,
        JComponent component,
        boolean toOpenInNewTab,
        boolean isLockable
    );

    /**
     * Same as {@link #addContent(String, String, String, boolean, JComponent, boolean, boolean)} for a view built from
     * unified components.
     */
    public abstract Content addUIContent(
        String contentName,
        @Nullable String tabName,
        @Nullable String toolwindowTitle,
        boolean reusable,
        Component component,
        boolean toOpenInNewTab,
        boolean isLockable
    );

    public abstract int getReusableContentsCount();

    public abstract Content getSelectedContent(boolean reusable);

    public abstract Content getSelectedContent();

    public abstract void closeContent(Content usageView);

    /**
     * Shows a short message pointing at the Find tool window, e.g. about a search in progress. A click on a link of
     * {@code htmlBody} closes the message and reports the {@code href} of the link to {@code linkListener}.
     */
    @RequiredUIAccess
    public abstract void notifyByBalloon(
        NotificationType type,
        String htmlBody,
        @Nullable Image icon,
        @Nullable ComponentEventListener<Component, HyperlinkEvent> linkListener
    );
}
