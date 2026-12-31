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
package consulo.bookmark.impl.internal;

import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.MessageBoxRemember;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * "Do not ask again" of a question which is remembered only when it is answered with yes.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public class BookmarkRemember implements MessageBoxRemember<Boolean> {
    private final BooleanSupplier myRemembered;
    private final Runnable myRemember;

    public BookmarkRemember(BooleanSupplier remembered, Runnable remember) {
        myRemembered = remembered;
        myRemember = remember;
    }

    @Override
    public void setValue(Boolean value) {
        if (value) {
            myRemember.run();
        }
    }

    @Override
    public @Nullable Boolean getValue() {
        return myRemembered.getAsBoolean() ? Boolean.TRUE : null;
    }

    @Override
    public LocalizeValue getMessageText() {
        return CommonLocalize.dialogOptionsDoNotShow();
    }
}
