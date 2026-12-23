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
package consulo.ui.ex.internal;

import consulo.ui.Component;
import consulo.ui.PopupPosition;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author VISTALL
 * @since 2026-08-08
 */
public interface AnchoredPopup {
    /**
     * Opens the popup at a point inside {@code target}, under whatever the point belongs to.
     *
     * @param x            pixels from the left of {@code target}
     * @param y            pixels from the top of {@code target}
     * @param anchorHeight height of whatever the point belongs to - the line, for a point at the top of one
     */
    @RequiredUIAccess
    void showAtPoint(Component target, int x, int y, int anchorHeight);

    /**
     * Opens the popup on the given side of what the point belongs to - over the line which starts at {@code y} and is
     * {@code anchorHeight} high, for {@link PopupPosition#TOP} - turned to the other side when there is no room for it.
     * <p/>
     * The component, list and tree popups of the unified frontends all place themselves this way. The default is for
     * an implementation which has no side to choose: it goes where {@link #showAtPoint(Component, int, int, int)}
     * puts it and {@code position} is not looked at.
     */
    @RequiredUIAccess
    default void showAtPoint(Component target, int x, int y, int anchorHeight, PopupPosition position) {
        showAtPoint(target, x, y, anchorHeight);
    }
}
