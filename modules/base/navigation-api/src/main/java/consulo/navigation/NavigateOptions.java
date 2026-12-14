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

/**
 * What a navigatable can do, as one answer: both questions are computed together, so they never disagree with each
 * other, and the answer does not change after it is given.
 *
 * @param canNavigate         the navigation is possible at all
 * @param canNavigateToSource the navigation ends in an editor - not in a dialog, a tool window or a settings page
 * @author VISTALL
 * @since 2026-12-14
 */
public record NavigateOptions(boolean canNavigate, boolean canNavigateToSource) {
    /**
     * Nowhere to go.
     */
    public static final NavigateOptions NONE = new NavigateOptions(false, false);
    /**
     * Goes somewhere, but not into an editor.
     */
    public static final NavigateOptions NAVIGATE = new NavigateOptions(true, false);
    /**
     * Goes into an editor.
     */
    public static final NavigateOptions SOURCE = new NavigateOptions(true, true);
    /**
     * Cannot be navigated to in the ordinary way, yet has a source to show.
     */
    public static final NavigateOptions SOURCE_ONLY = new NavigateOptions(false, true);

    /**
     * @return {@link #SOURCE} or {@link #NONE}: a navigation which, when possible, ends in an editor
     */
    public static NavigateOptions of(boolean canNavigate) {
        return canNavigate ? SOURCE : NONE;
    }

    public static NavigateOptions of(boolean canNavigate, boolean canNavigateToSource) {
        if (canNavigate) {
            return canNavigateToSource ? SOURCE : NAVIGATE;
        }
        return canNavigateToSource ? SOURCE_ONLY : NONE;
    }
}
