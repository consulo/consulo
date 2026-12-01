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
import consulo.ui.StaticPosition;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.HorizontalLayoutStyle;

/**
 * Dummy-but-creatable headless {@link HorizontalLayout}.
 *
 * @author VISTALL
 */
public class HeadlessHorizontalLayout extends HeadlessLayoutBase<StaticPosition> implements HorizontalLayout {
    @Override
    public HorizontalLayout add(Component component, StaticPosition constraint) {
        addChild(component);
        return this;
    }

    @Override
    public void addStyle(HorizontalLayoutStyle style) {
    }
}
