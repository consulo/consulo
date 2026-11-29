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
import consulo.ui.ColorPickerBuilder;
import consulo.ui.color.ColorValue;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The state of a colour picker question. How it is answered is up to the frontend.
 *
 * @author VISTALL
 * @since 2026-10-03
 */
public abstract class HeadlessColorPickerBuilderBase implements ColorPickerBuilder {
    private LocalizeValue myTitle = LocalizeValue.empty();
    private @Nullable ColorValue myColor;
    private boolean myWithAlpha;
    private boolean myAlphaAsPercent;
    private boolean myRecentColors = true;
    private boolean myPipette = true;
    protected @Nullable Consumer<ColorValue> myColorChangedConsumer;
    protected @Nullable String myId;

    @Override
    public ColorPickerBuilder id(String id) {
        myId = id;
        return this;
    }

    @Override
    public ColorPickerBuilder withTitle(LocalizeValue title) {
        myTitle = title;
        return this;
    }

    @Override
    public ColorPickerBuilder withColor(@Nullable ColorValue color) {
        myColor = color;
        return this;
    }

    @Override
    public ColorPickerBuilder withAlpha() {
        myWithAlpha = true;
        return this;
    }

    @Override
    public ColorPickerBuilder withAlphaAsPercent() {
        myWithAlpha = true;
        myAlphaAsPercent = true;
        return this;
    }

    @Override
    public ColorPickerBuilder disableRecentColors() {
        myRecentColors = false;
        return this;
    }

    @Override
    public ColorPickerBuilder disablePipette() {
        myPipette = false;
        return this;
    }

    @Override
    public ColorPickerBuilder onColorChanged(Consumer<ColorValue> consumer) {
        myColorChangedConsumer = consumer;
        return this;
    }

    public LocalizeValue getTitle() {
        return myTitle;
    }

    public @Nullable ColorValue getColor() {
        return myColor;
    }

    public boolean isWithAlpha() {
        return myWithAlpha;
    }

    public boolean isAlphaAsPercent() {
        return myAlphaAsPercent;
    }

    public boolean isRecentColors() {
        return myRecentColors;
    }

    public boolean isPipette() {
        return myPipette;
    }
}
