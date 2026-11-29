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
package consulo.lsp.ui.impl.internal;

import consulo.ui.impl.image.ImageReference;
import org.jspecify.annotations.Nullable;

/**
 * An icon of an icon library, kept as the bytes it was loaded from.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspImageReference implements ImageReference {
    private final byte[] myX1Data;
    private final @Nullable byte[] myX2Data;
    private final boolean mySVG;

    public LspImageReference(byte[] x1Data, @Nullable byte[] x2Data, boolean svg) {
        myX1Data = x1Data;
        myX2Data = x2Data;
        mySVG = svg;
    }

    public boolean isSVG() {
        return mySVG;
    }

    public byte[] getData() {
        return myX1Data;
    }
}
