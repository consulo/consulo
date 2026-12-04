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

import consulo.headless.ui.impl.HeadlessStyle;
import consulo.ui.image.IconLibraryManager;

/**
 * The style of the language server: its icons are the Codicons of the client wherever the Codicons icon theme has one,
 * so what the server draws looks like the client around it.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public class LspStyle extends HeadlessStyle {
    /**
     * The icon library of the Codicons icon theme plugin, which comes with the server; its dark one is {@link #CODICON_DARK}
     */
    public static final String CODICON_LIGHT = "codicon_light";
    public static final String CODICON_DARK = "codicon_dark";

    @Override
    public String getName() {
        return "Language Server";
    }

    @Override
    public String getIconLibraryId() {
        return IconLibraryManager.get().getLibraries().containsKey(CODICON_LIGHT) ? CODICON_LIGHT : IconLibraryManager.LIGHT_LIBRARY_ID;
    }

    /**
     * @return the library of the icons for a dark client
     */
    public String getDarkIconLibraryId() {
        return IconLibraryManager.get().getLibraries().containsKey(CODICON_DARK) ? CODICON_DARK : IconLibraryManager.DARK_LIBRARY_ID;
    }
}
