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
package consulo.lsp.ide.impl.internal;

import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.ui.impl.internal.LspImageSvg;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspImageExporterImpl implements LspImageExporter {
    @Override
    public @Nullable String toSvg(Image image, boolean dark) {
        return LspImageSvg.toSvg(image, dark);
    }

    @Override
    public @Nullable String toKey(Image image) {
        return LspImageSvg.toKey(image);
    }

    @Override
    public @Nullable String toPng(String key, boolean dark, int size) {
        return LspImageSvg.toPng(key, dark, size);
    }

    @Override
    public @Nullable String toColor(Image image) {
        return LspImageSvg.toColor(image);
    }

    @Override
    public List<String> listKeys() {
        return LspImageSvg.listKeys();
    }

    @Override
    public @Nullable String toSvg(String key, boolean dark) {
        return LspImageSvg.toSvg(key, dark);
    }
}
