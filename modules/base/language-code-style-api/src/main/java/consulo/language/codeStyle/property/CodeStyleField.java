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
package consulo.language.codeStyle.property;

import consulo.ui.PseudoComponent;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.function.Consumer;

/**
 * The field of a property whose value has more to it than a text, for example a list.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public interface CodeStyleField<T> extends PseudoComponent {
    interface Factory<T> {
        /**
         * @param onChange has to be called with every value the user has made
         */
        @RequiredUIAccess
        CodeStyleField<T> create(Consumer<T> onChange);
    }

    @RequiredUIAccess
    void setValue(T value);
}
