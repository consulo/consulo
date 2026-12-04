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

import consulo.headless.ui.impl.HeadlessHeavyPopup;
import consulo.ui.Component;
import consulo.ui.PopupOptions;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * A heavy popup whose list is chosen from through the client.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspHeavyPopup extends HeadlessHeavyPopup {
    public LspHeavyPopup(PopupOptions options) {
        super(options);
    }

    @Override
    @RequiredUIAccess
    protected void show(@Nullable Component target) {
        super.show(target);
        if (isVisible()) {
            LspPopupChooser.offer(this);
        }
    }
}
