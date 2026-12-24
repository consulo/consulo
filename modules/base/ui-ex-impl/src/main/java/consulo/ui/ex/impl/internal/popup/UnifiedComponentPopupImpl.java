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
package consulo.ui.ex.impl.internal.popup;

import consulo.component.ComponentManager;
import consulo.ui.Component;
import consulo.ui.HasFocus;
import consulo.ui.HeavyPopup;
import consulo.ui.LightPopup;
import consulo.ui.UIAccess;
import consulo.ui.Point2D;
import consulo.ui.Popup;
import consulo.ui.PopupOptions;
import consulo.ui.PopupPosition;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.InputDetails;
import org.jspecify.annotations.Nullable;

import java.awt.event.InputEvent;
import java.util.function.Supplier;

/**
 * @author VISTALL
 * @since 2026-08-08
 */
public class UnifiedComponentPopupImpl extends UnifiedPopupImpl {
    private final Component myContent;
    private final @Nullable Component myPreferableFocusComponent;
    private PopupOptions myOptions;
    private final @Nullable Supplier<Boolean> myCancelCallback;

    private @Nullable String myTitle;
    private @Nullable Popup myPopup;
    /** the surface of the popup this one was shown beside */
    private @Nullable Popup myBesideSurface;

    public UnifiedComponentPopupImpl(
        Component content,
        @Nullable Component preferableFocusComponent,
        @Nullable String title,
        PopupOptions options,
        @Nullable Supplier<Boolean> cancelCallback
    ) {
        myContent = content;
        myPreferableFocusComponent = preferableFocusComponent;
        myTitle = title;
        myOptions = options;
        myCancelCallback = cancelCallback;
    }

    @Override
    @RequiredUIAccess
    public void showCenteredInCurrentWindow(ComponentManager project) {
        show(null, null, 0);
    }

    @Override
    @RequiredUIAccess
    public void showBy(Component component, @Nullable InputDetails inputDetails) {
        show(component, null, 0);
    }

    @Override
    @RequiredUIAccess
    public void showBy(Component component, @Nullable InputDetails inputDetails, PopupPosition position) {
        myOptions = withPosition(myOptions, position);
        show(component, null, 0);
    }

    private static PopupOptions withPosition(PopupOptions options, PopupPosition position) {
        PopupOptions.Builder builder = PopupOptions.builder().position(position);
        if (!options.isCancelOnClickOutside()) {
            builder.disableCancelOnClickOutside();
        }
        if (!options.isCancelOnEscape()) {
            builder.disableCancelOnEscape();
        }
        if (!options.isRequestFocus()) {
            builder.disableRequestFocus();
        }
        if (options.isResizable()) {
            builder.resizable();
        }
        if (options.hasArrow()) {
            builder.arrow();
        }
        if (options.isMovable()) {
            builder.movable();
        }
        if (options.hasCloseButton()) {
            builder.closeButton();
        }
        return builder.build();
    }

    @Override
    @RequiredUIAccess
    public void showAtPoint(Component target, int x, int y, int anchorHeight) {
        show(target, new Point2D(x, y), anchorHeight);
    }

    @Override
    @RequiredUIAccess
    public void showAtPoint(Component target, int x, int y, int anchorHeight, PopupPosition position) {
        myOptions = withPosition(myOptions, position);
        show(target, new Point2D(x, y), anchorHeight);
    }

    @RequiredUIAccess
    private void show(@Nullable Component anchor, @Nullable Point2D anchorPoint, int anchorHeight) {
        if (isDisposed() || myPopup != null) {
            return;
        }

        // a popup which was given something to hang off is a light popup - only one with no target at all is placed
        Popup popup = createSurface(anchor != null);

        if (anchor != null && anchorPoint != null) {
            popup.showAt(anchor, anchorPoint.x(), anchorPoint.y(), anchorHeight);
        }
        else if (anchor != null && popup instanceof LightPopup light) {
            light.showBy(anchor);
        }
        else if (popup instanceof HeavyPopup heavy) {
            heavy.showInCenterOf(null);
        }

        if (myPreferableFocusComponent instanceof HasFocus hasFocus) {
            hasFocus.focus();
        }

        fireSurfaceShown();
    }

    @RequiredUIAccess
    private Popup createSurface(boolean anchored) {
        Popup popup = anchored ? LightPopup.create(myOptions) : HeavyPopup.create(myOptions);
        popup.setTitle(myTitle);
        popup.setContent(myContent);
        popup.addCloseListener(event -> cancel(null));

        myPopup = popup;

        fireBeforeShown();

        return popup;
    }

    @Override
    public @Nullable Popup getSurface() {
        return myPopup;
    }

    @Override
    @RequiredUIAccess
    protected void showBesideSurface(Popup surface) {
        if (isDisposed()) {
            return;
        }

        Popup popup = myPopup;
        if (popup != null) {
            // shown already, so it is only put back - by whichever way it was shown, a popup which was placed
            // rather than hung off something has nothing to be moved by
            if (popup instanceof LightPopup light) {
                myBesideSurface = surface;
                light.showBeside(surface);
            }
            return;
        }

        myBesideSurface = surface;

        if (createSurface(true) instanceof LightPopup light) {
            light.showBeside(surface);
        }

        // a companion of another popup leaves the keyboard where it is, unless it was built to take it
        if (myOptions.isRequestFocus() && myPreferableFocusComponent instanceof HasFocus hasFocus) {
            hasFocus.focus();
        }

        fireSurfaceShown();
    }

    @Override
    @RequiredUIAccess
    public void cancel(@Nullable InputEvent e) {
        if (isDisposed()) {
            return;
        }

        Popup popup = myPopup;
        myPopup = null;
        myBesideSurface = null;

        // closed whether or not it is up yet: a frontend may take a moment to open a popup, and one which is not
        // closed in that moment opens after the popup it belongs to is gone
        if (popup != null) {
            popup.close();
        }

        finish();
    }

    @Override
    @RequiredUIAccess
    protected void packSurface() {
        Popup popup = myPopup;
        if (popup != null && popup.isVisible()) {
            popup.pack();

            // a popup which stands at the start side of another one is held by its far edge, so a new size moves it
            Popup besideSurface = myBesideSurface;
            if (besideSurface != null && besideSurface.isVisible() && popup instanceof LightPopup light) {
                light.showBeside(besideSurface);
            }
        }
    }

    @Override
    public boolean canClose() {
        Supplier<Boolean> cancelCallback = myCancelCallback;
        return cancelCallback == null || Boolean.TRUE.equals(cancelCallback.get());
    }

    @Override
    public boolean isVisible() {
        Popup popup = myPopup;
        return popup != null && popup.isVisible();
    }

    @Override
    public @Nullable UIAccess getUIAccess() {
        Popup popup = myPopup;
        return popup == null ? null : popup.getUIAccess();
    }

    @Override
    public void setCaption(String title) {
        myTitle = title;

        Popup popup = myPopup;
        if (popup != null) {
            popup.setTitle(title);
        }
    }
}
