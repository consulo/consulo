/*
 * Copyright 2000-2026 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.memberPushDown;

import org.jspecify.annotations.Nullable;

public final class NewSubClassData {
    public static final NewSubClassData ABORT_REFACTORING = new NewSubClassData(null, null);

    private final @Nullable Object myContext;
    private final @Nullable String myNewClassName;

    public NewSubClassData(@Nullable Object context, @Nullable String newClassName) {
        myContext = context;
        myNewClassName = newClassName;
    }

    /**
     * Directory to create new class
     */
    public @Nullable Object getContext() {
        return myContext;
    }

    public @Nullable String getNewClassName() {
        return myNewClassName;
    }
}
