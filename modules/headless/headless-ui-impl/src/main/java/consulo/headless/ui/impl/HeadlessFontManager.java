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
import consulo.ui.UIAccess;
import consulo.ui.font.Font;
import consulo.ui.font.FontManager;
import consulo.ui.font.Typeface;
import org.jspecify.annotations.Nullable;

import java.net.URL;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Dummy-but-creatable headless {@link FontManager}.
 *
 * @author VISTALL
 */
public class HeadlessFontManager implements FontManager {
    @Override
    public boolean isRequiredPermission() {
        return false;
    }

    @Override
    public CompletableFuture<List<Typeface>> getAvailableTypefacesAsync(UIAccess uiAccess) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public @Nullable Typeface findTypeface(String familyName) {
        return null;
    }

    @Override
    public Font createFont(String fontName, int fontSize, int fontStyle) {
        return new HeadlessFont(fontName, fontSize, fontStyle);
    }

    @Override
    public CompletableFuture<Font> registerFontAsync(URL url, UIAccess uiAccess, Disposable parent) {
        String path = url.getPath();
        return CompletableFuture.completedFuture(new HeadlessFont(path.substring(path.lastIndexOf('/') + 1), 12, Font.PLAIN));
    }
}
