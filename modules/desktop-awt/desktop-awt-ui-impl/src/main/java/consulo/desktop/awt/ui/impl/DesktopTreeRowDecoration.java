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
package consulo.desktop.awt.ui.impl;

import consulo.localize.LocalizeValue;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.font.Font;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author VISTALL
 * @since 2026-10-10
 */
record DesktopTreeRowDecoration(@Nullable Font font, LocalizeValue suffixText, @Nullable Image suffixIcon, List<Line> lines) {
    static final DesktopTreeRowDecoration EMPTY = new DesktopTreeRowDecoration(null, LocalizeValue.empty(), null, List.of());

    /**
     * A line below the first one.
     *
     * @param alignedWith the part of the first line this one starts under
     */
    record Line(int alignedWith, List<Fragment> fragments) {
    }

    record Fragment(LocalizeValue text, SimpleTextAttributes attributes, @Nullable Image icon) {
    }
}
