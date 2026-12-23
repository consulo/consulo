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

import consulo.localize.LocalizeValue;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Length;
import consulo.ui.ListBoxBase;
import consulo.ui.RenderItem;
import consulo.ui.TextItemRenderer;
import consulo.ui.TransferHandler;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.model.FlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Base for dummy-but-creatable headless {@link ListBoxBase}s: holds the model and the transfer handler.
 *
 * @author VISTALL
 */
public abstract class HeadlessListBoxBase<E, V> extends HeadlessValueComponentBase<V> implements ListBoxBase<E> {
    private @Nullable TransferHandler<E> myTransferHandler;
    private TextItemRenderer<E> myTextRenderer = TextItemRenderer.defaultRenderer();
    private Predicate<E> mySeparator = item -> false;
    private final FlatDataModel<E> myModel;

    protected HeadlessListBoxBase(FlatDataModel<E> model) {
        myModel = model;
    }

    protected HeadlessListBoxBase(FlatDataModel<E> model, @Nullable V value) {
        super(value);
        myModel = model;
    }

    @Override
    public FlatDataModel<E> getDataModel() {
        return myModel;
    }

    @Override
    public boolean hasFocus() {
        return false;
    }

    @Override
    public void focus() {
    }

    @Override
    public void setFocusable(boolean focusable) {
    }

    @Override
    public boolean isFocusable() {
        return false;
    }

    @Override
    public void setRenderer(TextItemRenderer<E> renderer) {
        myTextRenderer = renderer;
    }

    @Override
    public void isSeparator(Predicate<E> predicate) {
        mySeparator = predicate;
    }

    public boolean isSeparatorItem(E item) {
        return mySeparator.test(item);
    }

    /**
     * Renders a row the way a frontend's list does.
     */
    @RequiredUIAccess
    public HeadlessTextItemPresentation render(E item, int index, boolean selected) {
        HeadlessTextItemPresentation presentation = new HeadlessTextItemPresentation();
        myTextRenderer.render(presentation, RenderItem.of(item, selected, false, index));
        return presentation;
    }

    @Override
    public void setRenderer(ComponentItemRenderer<E> renderer) {
    }

    @Override
    public void setSpeedSearchConverter(@Nullable Function<E, String> converter) {
    }

    @Override
    public @Nullable String getSpeedSearchText() {
        return null;
    }

    @Override
    public void setItemHeightGetter(@Nullable Function<E, Length> getter) {
    }

    @Override
    public void setTransferHandler(@Nullable TransferHandler<E> handler) {
        myTransferHandler = handler;
    }

    @Override
    public @Nullable TransferHandler<E> getTransferHandler() {
        return myTransferHandler;
    }

    @Override
    public void setPlaceholder(LocalizeValue text) {
    }
}
