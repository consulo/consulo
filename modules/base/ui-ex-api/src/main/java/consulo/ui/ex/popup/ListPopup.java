/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.ui.ex.popup;

import consulo.annotation.DeprecationInfo;
import consulo.ui.TextItemRenderer;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.popup.event.ListPopupKeyListener;
import org.jspecify.annotations.Nullable;

import javax.swing.event.ListSelectionListener;
import java.awt.event.InputEvent;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A popup window displaying a list of items (or other actions).
 *
 * @author mike
 * @see JBPopupFactory#createActionGroupPopup
 */
public interface ListPopup extends JBPopup {

    /**
     * Returns the popup step currently displayed in the popup.
     *
     * @return the popup step.
     */
    ListPopupStep getListStep();

    /**
     * Handles the selection of the currently focused item in the popup step.
     *
     * @param handleFinalChoices If true, the action of the focused item is always executed
     *                           (as if Enter was pressed). If false, and the focused item has a submenu, the submenu
     *                           is opened (as if the right arrow key was pressed).
     */
    void handleSelect(boolean handleFinalChoices);

    void handleSelect(boolean handleFinalChoices, InputEvent e);

    /**
     * If default selection is set, then handleSelect is invoked without showing a popup
     */
    void setHandleAutoSelectionBeforeShow(boolean autoHandle);

    @Deprecated
    @DeprecationInfo("Use addSelectionListener")
    void addListSelectionListener(ListSelectionListener listSelectionListener);

    /**
     * Tells {@code selectionListener} of the row the popup offers, each time it becomes another one - by the
     * keyboard, by the pointer moving over the rows, or by the list being filtered. The value is the one the step
     * holds for that row, and {@code null} when no row is selected.
     * <p/>
     * A popup may have a substep open beside the step it was created with. The row reported is always a row of the
     * step which is showing it: moving inside a substep reports the values of the substep, not the row of the owning
     * step the substep was opened from. A substep which opens is reported with the row it starts with -
     * {@code null} when it starts with none - since the popup offers the rows of another step from then on. When a
     * substep is closed and the popup stays, the selected value of the step which owned it is reported again, since
     * that is what the popup offers from then on.
     * <p/>
     * The selection the popup itself starts with is not something to wait for: the default row of the popup as it is
     * shown is as a rule selected without a report. What needs that row asks {@link #getSelectedValue()} once the
     * popup is up, or the step for its {@link ListPopupStep#getDefaultOptionIndex()}.
     * <p/>
     * A listener added while a substep is open need not be told of the rows of that substep. Nothing is reported
     * once the popup is closed.
     */
    void addSelectionListener(Consumer<Object> selectionListener);

    @RequiredUIAccess
    default void setRenderer(TextItemRenderer<?> renderer) {
    }

    /**
     * Offers a pin button which moves the popup's content somewhere permanent - the callback does the
     * moving and answers whether the popup should stay. Call before the popup is shown; a frontend whose
     * popups carry no title chrome accepts and ignores it.
     */
    @RequiredUIAccess
    default void setCouldPin(@Nullable Predicate<? super JBPopup> couldPin) {
    }

    @RequiredUIAccess
    default void setMinimumWidth(int width) {
    }

    /**
     * Hands every key pressed or released while the popup has the keyboard to {@code listener} - on whichever level
     * of the popup has it, and before the popup acts on the key. A listener answering true takes the key.
     */
    @RequiredUIAccess
    default void addKeyListener(ListPopupKeyListener listener) {
    }

    /**
     * The value of the selected row of the innermost step the popup has open - of the substep while one is open,
     * of the step the popup was created with otherwise. {@code null} when that step has no row selected.
     * <p/>
     * It says what the popup offers only while the popup is shown. Before that and after it was closed the answer may
     * be a row as well as {@code null}, so it does not tell whether the popup is up - {@link #isVisible()} and
     * {@link #isDisposed()} do.
     */
    default @Nullable Object getSelectedValue() {
        return null;
    }

    @RequiredUIAccess
    default void setSelectedValue(Object value) {
    }

    default @Nullable String getSpeedSearchText() {
        return null;
    }

    default boolean isShowSubmenuOnHover() {
        return false;
    }

    /**
     * If enabled then all items with submenus will be expanded on mouse hover.
     * If disabled then mouse click needed to expand submenu
     */
    default void setShowSubmenuOnHover(boolean showSubmenuOnHover) {
    }

    /**
     * If enabled then item will be executed on click even if submenu for this item is opened
     * If disabled then mouse click closes sub menu
     */
    default void setExecuteExpandedItemOnClick(boolean executeExpandedItemOnClick) {
    }
}
