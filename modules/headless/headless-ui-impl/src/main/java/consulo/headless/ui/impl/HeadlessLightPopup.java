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

import consulo.ui.Component;
import consulo.ui.LightPopup;
import consulo.ui.Popup;
import consulo.ui.PopupOptions;
import consulo.ui.PopupStyle;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * @author VISTALL
 */
public class HeadlessLightPopup extends HeadlessPopupBase implements LightPopup {
    public HeadlessLightPopup(PopupOptions options) {
        super(options);
    }

    @Override
    public void addStyle(PopupStyle style) {
    }

    @Override
    @RequiredUIAccess
    public void showBy(Component target) {
        show(target);
    }

    @Override
    @RequiredUIAccess
    public void showBeside(Popup owner) {
        // there is nowhere to place it again, and a popup which is up was shown already
        if (!isVisible()) {
            show(owner);
        }
    }
}
