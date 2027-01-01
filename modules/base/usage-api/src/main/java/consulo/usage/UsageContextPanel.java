/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.usage;

import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A view of the selected usages beside the list of usages - the code around them, who calls it, and the like.
 *
 * @see UsageContextPanelProvider
 */
public interface UsageContextPanel extends Disposable {
    /**
     * usage selection changes, panel should update its view for the newly select usages
     *
     * @param infos null means there are no usages to show
     */
    @RequiredUIAccess
    void updateLayout(@Nullable List<? extends UsageInfo> infos);

    Component getUIComponent();
}
