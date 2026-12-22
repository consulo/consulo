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
package consulo.ui.event;

import consulo.ui.Table;
import consulo.ui.event.details.InputDetails;
import consulo.ui.event.details.ProgrammaticInputDetails;
import org.jspecify.annotations.Nullable;

/**
 * A single click on the row of an item - not on its details. A click that selects the row comes after its
 * {@link TableSelectEvent} on some frontends and before it on others.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public final class TableClickEvent<Item> extends ComponentEvent<Table<Item>> {
    private final @Nullable Item myValue;

    public TableClickEvent(Table<Item> component, @Nullable Item value) {
        this(component, value, ProgrammaticInputDetails.INSTANCE);
    }

    public TableClickEvent(Table<Item> component, @Nullable Item value, InputDetails inputDetails) {
        super(component, inputDetails);
        myValue = value;
    }

    public @Nullable Item getValue() {
        return myValue;
    }
}
