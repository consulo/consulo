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
package consulo.lsp.ide.impl.internal.platform;

import consulo.platform.impl.PlatformBase;
import consulo.ui.UIAccess;

import java.io.File;
import java.net.URL;

/**
 * The machine the language server runs on. It has no desktop of its own to open anything in.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspPlatformImpl extends PlatformBase {
    public LspPlatformImpl() {
        super(LOCAL, LOCAL, getSystemJvmProperties());
    }

    @Override
    public void openInBrowser(URL url) {
    }

    @Override
    public void openFileInFileManager(File file, UIAccess uiAccess) {
    }

    @Override
    public void openDirectoryInFileManager(File file, UIAccess uiAccess) {
    }
}
