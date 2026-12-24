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

import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.RenderItem;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBoxBase;
import consulo.ui.ComboBoxStyle;
import consulo.ui.ComponentItemRenderer;
import consulo.ui.Length;
import consulo.ui.TextItemRenderer;
import consulo.ui.model.FlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * Base for dummy-but-creatable headless {@link ComboBoxBase}s: holds the model.
 *
 * @author VISTALL
 */
public abstract class HeadlessComboBoxBase<E, V> extends HeadlessValueComponentBase<V> implements ComboBoxBase<E> {
    private final FlatDataModel<E> myModel;
    private @Nullable TextItemRenderer<E> myTextRenderer;

    protected HeadlessComboBoxBase(FlatDataModel<E> model) {
        myModel = model;
    }

    protected HeadlessComboBoxBase(FlatDataModel<E> model, @Nullable V value) {
        super(value);
        myModel = model;
    }

    @Override
    public void addStyle(ComboBoxStyle style) {
    }

    @Override
    public FlatDataModel<E> getDataModel() {
        return myModel;
    }

    @Override
    public void setRenderer(TextItemRenderer<E> renderer) {
        myTextRenderer = renderer;
    }

    /**
     * How an item is told as text; without a renderer it is its own text.
     */
    @RequiredUIAccess
    public HeadlessTextItemPresentation renderItem(@Nullable E item, int index) {
        HeadlessTextItemPresentation presentation = new HeadlessTextItemPresentation();
        TextItemRenderer<E> renderer = myTextRenderer;
        if (renderer != null) {
            renderer.render(presentation, RenderItem.of(item, false, false, index));
        }
        else if (item != null) {
            presentation.append(LocalizeValue.of(item.toString()));
        }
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
}
