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

import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Base for dummy-but-creatable headless {@link ValueComponent}s: holds a single value field.
 *
 * @author VISTALL
 */
public abstract class HeadlessValueComponentBase<V> extends HeadlessComponentBase implements ValueComponent<V> {
    private @Nullable V myValue;

    public HeadlessValueComponentBase() {
    }

    public HeadlessValueComponentBase(@Nullable V value) {
        myValue = value;
    }

    protected @Nullable V normalize(@Nullable V value) {
        return value;
    }

    @Override
    public @Nullable V getValue() {
        return myValue;
    }

    @Override
    @RequiredUIAccess
    @SuppressWarnings({"unchecked", "NullAway"})
    public void setValue(@Nullable V value, boolean fireListeners) {
        V newValue = normalize(value);
        if (Objects.equals(myValue, newValue)) {
            return;
        }
        myValue = newValue;
        if (fireListeners) {
            getListenerDispatcher(ValueComponentEvent.class).onEvent(new ValueComponentEvent<>(this, newValue));
        }
    }
}
