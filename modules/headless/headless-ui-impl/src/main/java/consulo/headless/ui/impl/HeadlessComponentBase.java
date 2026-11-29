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
package consulo.headless.ui.impl;

import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.ui.event.AttachEvent;
import consulo.ui.*;
import consulo.ui.impl.BorderBuilderImpl;
import consulo.ui.impl.PaddingBuilderImpl;
import consulo.ui.color.ColorValue;
import consulo.ui.cursor.Cursor;
import consulo.ui.event.ComponentEvent;
import consulo.ui.event.ComponentEventListener;
import consulo.ui.font.Font;
import consulo.ui.font.FontManager;
import consulo.ui.impl.UIDataObject;
import consulo.ui.internal.UIInternal;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

/**
 * Base for dummy-but-creatable headless {@code consulo.ui} components. Component-wide behaviour
 * (user data, listener dispatch, borders) is delegated to the shared {@link UIDataObject}, exactly
 * as the AWT/web backends do; visibility/enabled/size/font/parent are plain in-memory state.
 * <p>
 * These components never render; they only need to be constructable and hold trivial state so the
 * real {@code Unified*}/UI code can run headlessly.
 *
 * @author VISTALL
 */
public abstract class HeadlessComponentBase implements Component, HasSize {
    private final UIDataObject myDataObject = new UIDataObject();

    private boolean myVisible = true;
    private boolean myEnabled = true;
    private @Nullable Component myParent;
    private @Nullable ColorValue myForegroundColor;
    private @Nullable ColorValue myBackgroundColor;
    private @Nullable Cursor myCursor;

    public void setParentComponent(@Nullable Component parent) {
        myParent = parent;
    }

    /**
     * Tells the listeners of this component it now sits in a window. There is no screen to attach to, so being
     * reachable from a window is all that attaching means here.
     */
    public void fireAttached() {
        getListenerDispatcher(AttachEvent.class).onEvent(new AttachEvent(this));
    }

    @Override
    public @Nullable UIAccess getUIAccess() {
        return UIInternal.get()._UIAccess_get();
    }

    @Override
    public <T> void putUserData(Key<T> key, @Nullable T value) {
        myDataObject.putUserData(key, value);
    }

    @Override
    public <T> @Nullable T getUserData(Key<T> key) {
        return myDataObject.getUserData(key);
    }

    @Override
    public BorderBuilder borderBuilder() {
        return new BorderBuilderImpl(myDataObject, () -> {
        });
    }

    @Override
    public PaddingBuilder paddingBuilder() {
        return new PaddingBuilderImpl(myDataObject, () -> {
        });
    }

    @Override
    public boolean isVisible() {
        return myVisible;
    }

    @Override
    public void setVisible(boolean value) {
        myVisible = value;
    }

    @Override
    public boolean isEnabled() {
        return myEnabled;
    }

    @Override
    public void setEnabled(boolean value) {
        myEnabled = value;
    }

    @Override
    public @Nullable Component getParent() {
        return myParent;
    }

    @Override
    public <C extends Component, E extends ComponentEvent<C>> Disposable addListener(
        Class<? extends E> eventClass,
        ComponentEventListener<C, E> listener
    ) {
        return myDataObject.addListener(eventClass, listener);
    }

    @Override
    public <C extends Component, E extends ComponentEvent<C>> ComponentEventListener<C, E> getListenerDispatcher(Class<E> eventClass) {
        return myDataObject.getDispatcher(eventClass);
    }

    public void setAccessibleName(consulo.localize.LocalizeValue name) {
    }

    public void setAccessibleDescription(consulo.localize.LocalizeValue description) {
    }

    @Override
    public void setWidth(Length width) {
    }

    @Override
    public void setHeight(Length height) {
    }

    @Override
    public void setMinWidth(Length width) {
    }

    @Override
    public void setMinHeight(Length height) {
    }

    @Override
    public @Nullable ColorValue getForegroundColor() {
        return myForegroundColor;
    }

    @Override
    public void setForegroundColor(@Nullable ColorValue foreground) {
        myForegroundColor = foreground;
    }

    @Override
    public @Nullable ColorValue getBackgroundColor() {
        return myBackgroundColor;
    }

    @Override
    public void setBackgroundColor(@Nullable ColorValue background) {
        myBackgroundColor = background;
    }

    @Override
    public @Nullable Cursor getCursor() {
        return myCursor;
    }

    @Override
    public void setCursor(@Nullable Cursor cursor) {
        myCursor = cursor;
    }

    @Override
    public void setToolTip(@Nullable ToolTip toolTip) {
    }
}
