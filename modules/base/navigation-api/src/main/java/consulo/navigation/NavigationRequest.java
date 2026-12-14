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
package consulo.navigation;

import consulo.ui.event.ComponentEvent;
import consulo.ui.Component;
import consulo.component.ComponentManager;
import consulo.util.dataholder.UserDataHolderBase;
import org.jspecify.annotations.Nullable;

/**
 * What is asked from a navigation: the input of {@link Navigatable#navigateAsync()}. More can be passed as user data.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
public final class NavigationRequest extends UserDataHolderBase {
    private final @Nullable ComponentManager myProject;
    private final boolean myRequestFocus;
    private boolean myPreserveState;
    private @Nullable ComponentEvent<?> myEvent;

    private NavigationRequest(@Nullable ComponentManager project, boolean requestFocus) {
        myProject = project;
        myRequestFocus = requestFocus;
    }

    public static NavigationRequest of(@Nullable ComponentManager project, boolean requestFocus) {
        return new NavigationRequest(project, requestFocus);
    }

    /**
     * When the target is already shown, keep its place (the caret of an open editor) as it is.
     */
    public NavigationRequest withPreserveState(boolean preserveState) {
        myPreserveState = preserveState;
        return this;
    }

    /**
     * The UI event the navigation comes from - a click, a key - when there is one: it tells which component the user
     * acted on, so that what the navigation shows meanwhile is shown there.
     */
    public NavigationRequest withEvent(@Nullable ComponentEvent<?> event) {
        myEvent = event;
        return this;
    }

    public @Nullable ComponentEvent<?> event() {
        return myEvent;
    }

    /**
     * @return the component the user acted on, {@code null} when the navigation was not asked from one
     */
    public @Nullable Component component() {
        ComponentEvent<?> event = myEvent;
        return event == null ? null : event.getComponent();
    }

    /**
     * @return the project the navigation was asked in, {@code null} when the caller knows none
     */
    public @Nullable ComponentManager project() {
        return myProject;
    }

    /**
     * @return whether the focus is moved to what is navigated to
     */
    public boolean requestFocus() {
        return myRequestFocus;
    }

    public boolean preserveState() {
        return myPreserveState;
    }
}
