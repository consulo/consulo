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
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import org.jspecify.annotations.Nullable;

/**
 * Headless {@link TwoComponentSplitLayout} keeping its two sides.
 *
 * @author VISTALL
 */
public class HeadlessTwoComponentSplitLayout extends HeadlessSplitSlots implements TwoComponentSplitLayout {
    private static final int FIRST = 0;
    private static final int SECOND = 1;

    public HeadlessTwoComponentSplitLayout() {
        super(2);
    }

    private int myProportion = 50;
    private SplitLayoutPosition myPosition = SplitLayoutPosition.HORIZONTAL;

    @Override
    public void setProportion(int percent) {
        myProportion = percent;
    }

    public int getProportion() {
        return myProportion;
    }

    @Override
    public void setPosition(SplitLayoutPosition position) {
        myPosition = position;
    }

    public SplitLayoutPosition getPosition() {
        return myPosition;
    }

    @Override
    public void setFirstComponent(@Nullable Component component) {
        setSlot(FIRST, component);
    }

    @Override
    public void setSecondComponent(@Nullable Component component) {
        setSlot(SECOND, component);
    }
}
