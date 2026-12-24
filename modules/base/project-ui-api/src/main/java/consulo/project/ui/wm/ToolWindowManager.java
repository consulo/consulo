/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.project.ui.wm;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.disposer.Disposable;
import consulo.project.Project;
import consulo.project.ui.notification.NotificationType;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.ui.ex.toolWindow.ToolWindowAnchor;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import javax.swing.JComponent;

/**
 * If you want to register a toolwindow, which will be enabled during the dumb mode, please use {@link ToolWindowManager}'s
 * registration methods which have 'canWorkInDumMode' parameter.
 */
@ServiceAPI(value = ComponentScope.PROJECT, lazy = false)
public abstract class ToolWindowManager {
    public abstract Project getProject();

    public abstract boolean canShowNotification(String toolWindowId);

    public static ToolWindowManager getInstance(Project project) {
        return project.getInstance(ToolWindowManager.class);
    }

    @Deprecated
    @DeprecationInfo("Use extension ToolWindowFactory")
    @RequiredUIAccess
    public abstract ToolWindow registerToolWindow(String id, boolean canCloseContent, ToolWindowAnchor anchor);

    @Deprecated
    @DeprecationInfo("Use extension ToolWindowFactory")
    @RequiredUIAccess
    public abstract ToolWindow registerToolWindow(String id, boolean canCloseContent, ToolWindowAnchor anchor, boolean secondary);

    @Deprecated
    @DeprecationInfo("Use extension ToolWindowFactory")
    @RequiredUIAccess
    public abstract ToolWindow registerToolWindow(
        String id,
        boolean canCloseContent,
        ToolWindowAnchor anchor,
        Disposable parentDisposable,
        boolean canWorkInDumbMode
    );

    @Deprecated
    @DeprecationInfo("Use extension ToolWindowFactory")
    @RequiredUIAccess
    public abstract ToolWindow registerToolWindow(
        String id,
        boolean canCloseContent,
        ToolWindowAnchor anchor,
        Disposable parentDisposable,
        boolean canWorkInDumbMode,
        boolean secondary
    );

    @Deprecated
    @DeprecationInfo("Use extension ToolWindowFactory")
    @RequiredUIAccess
    public ToolWindow registerToolWindow(String id, boolean canCloseContent, ToolWindowAnchor anchor, Disposable parentDisposable) {
        return registerToolWindow(id, canCloseContent, anchor, parentDisposable, false);
    }

    /**
     * does nothing if tool window with specified isn't registered.
     */
    @RequiredUIAccess
    public abstract void unregisterToolWindow(String id);

    public abstract void activateEditorComponent();

    /**
     * @return <code>true</code> if and only if editor component is active.
     */
    public abstract boolean isEditorComponentActive();

    /**
     * @return array of <code>id</code>s of all registered tool windows.
     */
    public abstract String[] getToolWindowIds();

    /**
     * @return <code>ID</code> of currently active tool window or <code>null</code> if there is no active
     * tool window.
     * <p>
     * Readable from any thread: the toggle actions of a tool window ask for it from {@code update}, which the
     * action updater runs off the ui thread, and a stale id there is harmless - the action is updated again.
     */
    public abstract @Nullable String getActiveToolWindowId();

    /**
     * @return registered tool window with specified <code>id</code>. If there is no registered
     * tool window with specified <code>id</code> then the method returns <code>null</code>.
     */
    public abstract @Nullable ToolWindow getToolWindow(String id);

    /**
     * Puts specified runnable to the tail of current command queue.
     */
    public abstract void invokeLater(@RequiredUIAccess Runnable runnable);

    /**
     * Utility method for quick access to the focus manager
     */
    public abstract IdeFocusManager getFocusManager();

    public abstract void notifyByBalloon(String toolWindowId, NotificationType type, String htmlBody);

    /**
     * Shows a short message pointing at the tool window. A click on a link of {@code htmlBody} closes the message and
     * reports the {@code href} of the link to {@code linkListener}.
     */
    @RequiredUIAccess
    public abstract void notifyByBalloon(
        String toolWindowId,
        NotificationType type,
        String htmlBody,
        @Nullable Image icon,
        @Nullable ComponentEventListener<Component, HyperlinkEvent> linkListener
    );

    /**
     * Hides the balloon {@link #notifyByBalloon} put up next to the tool window, if one is still showing.
     */
    @RequiredUIAccess
    public abstract void hideToolWindowBalloon(String id);

    public abstract boolean isMaximized(ToolWindow wnd);

    public abstract void setMaximized(ToolWindow wnd, boolean maximized);

    public Image getLocationIcon(String toolWindowId, Image fallbackImage) {
        return fallbackImage;
    }

    /**
     * Asks the factories in a background thread, the tool windows are registered and unregistered later. Can be called from any thread.
     *
     * @see ToolWindowFactory#validate(Project)
     */
    public abstract void revalidateToolWindows();

    // region AWT & Swing dependency

    /**
     * Register specified tool window into IDE window system.
     *
     * @param id        <code>id</code> of tool window to be registered.
     * @param component <code>component</code> which represents tool window content.
     *                  May be null. Content can be further added via content manager for this tool window (See {@link ToolWindow#getContentManager()})
     * @param anchor    the default anchor for first registration. It uses only first time the
     *                  tool window with the specified <code>id</code> is being registered into the window system.
     *                  After the first registration window's anchor is stored in project file
     *                  and <code>anchor</code> is ignored.
     * @return tool window
     * @throws IllegalArgumentException if the same window is already installed or one
     *                                  of the parameters is <code>null</code>.
     * @deprecated {@link ToolWindowManager#registerToolWindow(String, boolean, ToolWindowAnchor)}
     */
    @Deprecated
    public abstract ToolWindow registerToolWindow(String id, JComponent component, ToolWindowAnchor anchor);

    /**
     * @deprecated {@link ToolWindowManager#registerToolWindow(String, boolean, ToolWindowAnchor)}
     */
    @Deprecated
    @RequiredUIAccess
    public ToolWindow registerToolWindow(String id, JComponent component, ToolWindowAnchor anchor, Disposable parentDisposable) {
        return registerToolWindow(id, component, anchor, parentDisposable, false, false);
    }

    /**
     * @deprecated {@link ToolWindowManager#registerToolWindow(String, boolean, ToolWindowAnchor)}
     */
    @Deprecated
    @RequiredUIAccess
    public ToolWindow registerToolWindow(
        String id,
        JComponent component,
        ToolWindowAnchor anchor,
        Disposable parentDisposable,
        boolean canWorkInDumbMode
    ) {
        return registerToolWindow(id, component, anchor, parentDisposable, canWorkInDumbMode, false);
    }

    /**
     * @deprecated {@link ToolWindowManager#registerToolWindow(String, boolean, ToolWindowAnchor)}
     */
    @Deprecated
    @RequiredUIAccess
    public abstract ToolWindow registerToolWindow(
        String id,
        JComponent component,
        ToolWindowAnchor anchor,
        Disposable parentDisposable,
        boolean canWorkInDumbMode,
        boolean canCloseContents
    );

    // endregion
}
