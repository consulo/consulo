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
package consulo.desktop.qt.ui.impl;

import consulo.localize.LocalizeValue;
import consulo.ui.TextAttribute;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

/**
 * @param lineAlignment for a fragment which starts a new line, the number of the fragment of the first line this
 *                      line starts under, otherwise {@link #NO_LINE}
 */
public record DesktopQtTextFragment(LocalizeValue text, TextAttribute attribute, @Nullable Image icon, int lineAlignment) {
    public static final int NO_LINE = -1;
    public static final int ICON_GAP = 1;

    public DesktopQtTextFragment(LocalizeValue text, TextAttribute attribute) {
        this(text, attribute, null, NO_LINE);
    }

    public static DesktopQtTextFragment icon(Image icon) {
        return new DesktopQtTextFragment(LocalizeValue.empty(), TextAttribute.REGULAR, icon, NO_LINE);
    }

    public static DesktopQtTextFragment newLine(int alignedWith) {
        return new DesktopQtTextFragment(LocalizeValue.of("\n"), TextAttribute.REGULAR, null, alignedWith);
    }

    public boolean isNewLine() {
        return lineAlignment != NO_LINE;
    }
}
