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
package consulo.application.concurrent.coroutine;

import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.CoroutineContext;

/**
 * For coroutines which end in the component they were started from.
 * <p/>
 * The context of a project belongs to the UI its frame is shown in. A dialog can be shown in another one, always when
 * the project has no frame, like the default one.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class CurrentUICoroutineContext {
    private CurrentUICoroutineContext() {
    }

    /**
     * @return a copy of the context, whose UI steps run on the UI this is called from
     */
    @RequiredUIAccess
    public static CoroutineContext of(CoroutineContext context) {
        CoroutineContext copy = context.copy();
        copy.putCopyableUserData(UIAccess.KEY, UIAccess.current());
        return copy;
    }
}
