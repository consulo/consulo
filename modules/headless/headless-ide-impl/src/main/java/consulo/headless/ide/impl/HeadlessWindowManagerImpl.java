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
package consulo.headless.ide.impl;

import consulo.annotation.component.ServiceImpl;
import consulo.project.Project;
import consulo.project.ui.internal.IdeFrameEx;
import consulo.project.ui.internal.ToolWindowLayout;
import consulo.project.ui.internal.WindowManagerEx;
import consulo.project.ui.wm.IdeFrame;
import consulo.project.ui.wm.IdeFrameState;
import consulo.project.ui.wm.StatusBar;
import consulo.project.ui.wm.event.WindowManagerListener;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentEvent;
import java.util.HashMap;
import java.util.Map;

/**
 * Headless {@link WindowManagerEx}: keeps a project-&gt;frame map and creates a headless frame, but
 * every geometry/focus/window method is a no-op returning null/empty.
 *
 * @author VISTALL
 */
@SuppressWarnings("NullAway")
public class HeadlessWindowManagerImpl extends WindowManagerEx {
    private final Map<Project, HeadlessIdeFrame> myProject2Frame = new HashMap<>();

    @Override
    public boolean isAlphaModeSupported() {
        return false;
    }

    @Override
    public void setAlphaModeRatio(Window window, float ratio) {
    }

    @Override
    public boolean isAlphaModeEnabled(Window window) {
        return false;
    }

    @Override
    public void setAlphaModeEnabled(Window window, boolean state) {
    }

    @Override
    public consulo.ui.@Nullable Window suggestParentWindow(@Nullable Project project) {
        return null;
    }

    @Override
    public @Nullable StatusBar getStatusBar(Project project) {
        IdeFrameEx ideFrame = getIdeFrame(project);
        return ideFrame == null ? null : ideFrame.getStatusBar();
    }

    @Override
    public StatusBar getStatusBar(Component c) {
        return null;
    }

    @Override
    public StatusBar getStatusBar(consulo.ui.Component c, @Nullable Project project) {
        if (project == null) {
            return null;
        }
        return getStatusBar(project);
    }

    @Override
    public IdeFrameEx getIdeFrame(@Nullable Project project) {
        return myProject2Frame.get(project);
    }

    @Override
    public boolean isInsideScreenBounds(int x, int y, int width) {
        return false;
    }

    @Override
    public boolean isInsideScreenBounds(int x, int y) {
        return false;
    }

    @Override
    public IdeFrame[] getAllProjectFrames() {
        return new IdeFrame[0];
    }

    @Override
    public @Nullable IdeFrame findVisibleIdeFrame() {
        return null;
    }

    @Override
    public void addListener(WindowManagerListener listener) {
    }

    @Override
    public void removeListener(WindowManagerListener listener) {
    }

    @Override
    public boolean isFullScreenSupportedInCurrentOS() {
        return false;
    }

    @RequiredUIAccess
    @Override
    public IdeFrameEx allocateFrame(Project project, @Nullable IdeFrameState state) {
        UIAccess.assertIsUIThread();

        HeadlessIdeFrame frame = createFrame(project);
        myProject2Frame.put(project, frame);

        return frame;
    }

    protected HeadlessIdeFrame createFrame(Project project) {
        return new HeadlessIdeFrame(project);
    }

    @Override
    public void releaseFrame(IdeFrameEx frame) {
        myProject2Frame.remove(frame.getProject());
    }

    @Override
    public Component getFocusedComponent(Window window) {
        return null;
    }

    @Override
    public @Nullable Component getFocusedComponent(@Nullable Project project) {
        return null;
    }

    @Override
    public consulo.ui.Window getMostRecentFocusedWindow() {
        return null;
    }

    @RequiredUIAccess
    @Override
    public @Nullable IdeFrame findFrameFor(@Nullable Project project) {
        return project == null ? null : myProject2Frame.get(project);
    }

    @Override
    public ToolWindowLayout getLayout() {
        return null;
    }

    @Override
    public void setLayout(ToolWindowLayout layout) {
    }

    @Override
    public void dispatchComponentEvent(ComponentEvent e) {
    }

    @Override
    public Rectangle getScreenBounds() {
        return null;
    }

    @Override
    public Rectangle getScreenBounds(Project project) {
        return null;
    }

    @Override
    public void setWindowMask(Window window, Shape mask) {
    }

    @Override
    public void setWindowShadow(Window window, WindowShadowMode mode) {
    }

    @Override
    public void resetWindow(Window window) {
    }

    @Override
    public void hideDialog(JDialog dialog, Project project) {
    }

    @Override
    public void adjustContainerWindow(Component c, Dimension oldSize, Dimension newSize) {
    }

    @Override
    public void disposeRootFrame() {
    }
}
