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
package consulo.codeEditor.impl.internal.popup;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.ui.Component;
import consulo.ui.Point2D;
import consulo.ui.PopupPosition;
import consulo.ui.RelativePoint2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.internal.AnchoredPopup;
import consulo.ui.ex.popup.JBPopup;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-08-08
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.UNIFIED)
public class UnifiedEditorPopupHelperImpl implements EditorPopupHelper {
    @Override
    public RelativePoint2D guessBestPopupLocation(Editor editor) {
        CaretPixelLocation location = anchorLocation(editor);
        if (location == null) {
            return RelativePoint2D.of(editor.getContentUIComponent(), new Point2D(0, 0));
        }
        return RelativePoint2D.of(editor.getContentUIComponent(), new Point2D(location.x(), location.y() + location.height()));
    }

    @Override
    public boolean isBestPopupLocationVisible(Editor editor) {
        return anchorLocation(editor) != null;
    }

    @Override
    @RequiredUIAccess
    public void showPopupInBestPositionFor(Editor editor, JBPopup popup) {
        showAtAnchor(editor, popup, null);
    }

    @Override
    @RequiredUIAccess
    public void showPopupAboveBestPositionFor(Editor editor, JBPopup popup) {
        showAtAnchor(editor, popup, PopupPosition.TOP);
    }

    /**
     * The frontend measures the popup, so a popup over the line is not placed here: it is given the line and the side
     * of it to go to.
     *
     * @param position {@code null} for where the popup goes by itself - under the line
     */
    @RequiredUIAccess
    private static void showAtAnchor(Editor editor, JBPopup popup, @Nullable PopupPosition position) {
        if (!(popup instanceof AnchoredPopup anchoredPopup)) {
            popup.showCenteredInCurrentWindow(editor.getProject());
            return;
        }

        CaretPixelLocation location = anchorLocation(editor);
        Component target = editor.getContentUIComponent();
        int x = location == null ? 0 : location.x();
        int y = location == null ? 0 : location.y();
        int height = location == null ? 0 : location.height();

        if (position == null) {
            anchoredPopup.showAtPoint(target, x, y, height);
        }
        else {
            anchoredPopup.showAtPoint(target, x, y, height, position);
        }
    }

    /**
     * Where the popup goes: at {@link EditorPopupHelper#ANCHOR_POPUP_POSITION} when it is set - the options gear after
     * a name being typed, say - and at the caret otherwise.
     */
    private static @Nullable CaretPixelLocation anchorLocation(Editor editor) {
        if (!(editor instanceof CaretPixelLocationProvider provider)) {
            return null;
        }

        VisualPosition anchor = editor.getUserData(ANCHOR_POPUP_POSITION);
        if (anchor != null) {
            CaretPixelLocation location = provider.getOffsetPixelLocation(editor.visualPositionToOffset(anchor));
            if (location != null) {
                return location;
            }
        }
        return provider.getCaretPixelLocation();
    }
}
