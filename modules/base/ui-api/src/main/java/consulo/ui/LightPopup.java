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
package consulo.ui;

import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.internal.UIInternal;

/**
 * A popup which hangs off something on screen - it carries no chrome of its own, it does not dim what is behind it,
 * and it goes away as soon as it loses interest. What a completion list, a hint or a submenu is shown with.
 * <p/>
 * It always has a target. A popup with nothing to point at is a {@link HeavyPopup}.
 * <p/>
 * A {@link PopupStyle} given to it wins over {@link #setBackgroundColor} for the fill - only one of
 * {@link PopupStyle#INFO}, {@link PopupStyle#SUCCESS}, {@link PopupStyle#WARNING} and {@link PopupStyle#ERROR} is kept,
 * the last one given.
 * <p/>
 * A click on the popup belongs to the popup - it never reaches what lies under it.
 * <p/>
 * A frontend may take a moment to open the popup, so {@link #isVisible()} can answer {@code false} right after
 * {@link #showAt} returns. A popup closed in that moment does not open at all.
 * <p/>
 * {@link #close()} ends the popup: its close listeners are called once, whether it was up, still opening or never
 * managed to open, and the popup is disposed, taking with it whatever was registered under it. Disposing the popup
 * closes it the same way. A closed popup is not shown again - what wants it back creates a new one.
 *
 * @author VISTALL
 * @since 2026-08-02
 */
public non-sealed interface LightPopup extends Popup, HasComponentStyle<PopupStyle> {
    static LightPopup create(PopupOptions options) {
        return UIInternal.get()._LightPopup_create(options);
    }

    /**
     * Opens the popup against {@code target}, which is where it stays should the frame move under it.
     */
    @RequiredUIAccess
    void showBy(Component target);

    /**
     * Opens the popup beside another popup, their tops aligned - at the end side of {@code owner}, at its start side
     * when the end has no room. What {@link PopupOptions#getPosition()} says is not asked. The popup is a companion
     * of {@code owner}, not a step of it: a click in it is not a click outside of {@code owner}, so it does not
     * dismiss {@code owner}, and it takes the focus only when its options ask for it.
     * <p/>
     * Called for a popup which is already up, it places the popup again without opening it anew - for a popup whose
     * size changed, or whose {@code owner} changed its size or moved.
     * <p/>
     * {@code owner} is expected to be shown. One which is still opening is waited for where the frontend can tell,
     * one which was closed leaves the popup as it is. Whether the popup goes down together with {@code owner} is the
     * frontend's choice, so whoever shows it closes it from the close listener of {@code owner}.
     */
    @RequiredUIAccess
    void showBeside(Popup owner);

    /**
     * Moves a popup opened with {@link #showAt} to another point of the same target, for a popup which follows
     * something that moves - a place in the text of an editor which is scrolled or typed in. The popup is not opened
     * again: the focus stays where it is, and what it shows is left as it is. A popup which is still opening goes up
     * at the new point.
     * <p/>
     * A popup which was closed ignores it. What it does to a popup opened against a whole component with
     * {@link #showBy} is the frontend's choice.
     *
     * @param x            pixels from the left of the target
     * @param y            pixels from the top of the target
     * @param anchorHeight height of whatever the point belongs to, as for {@link #showAt}
     */
    @RequiredUIAccess
    default void moveTo(int x, int y, int anchorHeight) {
    }
}
