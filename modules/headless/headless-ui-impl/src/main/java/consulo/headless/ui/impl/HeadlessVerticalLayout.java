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

import consulo.ui.layout.LayoutConstraint;
import consulo.ui.layout.LayoutStyle;
import consulo.ui.layout.VerticalLayout;

/**
 * Dummy-but-creatable headless {@link VerticalLayout}.
 *
 * @author VISTALL
 */
public class HeadlessVerticalLayout extends HeadlessLayoutBase<LayoutConstraint> implements VerticalLayout {
    @Override
    public void addStyle(LayoutStyle style) {
    }
}
