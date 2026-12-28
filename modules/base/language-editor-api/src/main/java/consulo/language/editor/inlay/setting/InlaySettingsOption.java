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
package consulo.language.editor.inlay.setting;

import consulo.localize.LocalizeValue;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A kind of hints of an {@link InlayProviderSettingsModel} which can be turned off alone.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class InlaySettingsOption {
    private final String myId;
    private final LocalizeValue myName;
    private final LocalizeValue myDescription;
    private final BooleanSupplier myLoader;
    private final Consumer<Boolean> myStorer;

    private boolean myValue;

    /**
     * @param loader reads the option from the settings
     * @param storer writes the option to the settings
     */
    public InlaySettingsOption(
        String id,
        LocalizeValue name,
        LocalizeValue description,
        BooleanSupplier loader,
        Consumer<Boolean> storer
    ) {
        myId = id;
        myName = name;
        myDescription = description;
        myLoader = loader;
        myStorer = storer;
        myValue = loader.getAsBoolean();
    }

    public String getId() {
        return myId;
    }

    public LocalizeValue getName() {
        return myName;
    }

    public LocalizeValue getDescription() {
        return myDescription;
    }

    public boolean getValue() {
        return myValue;
    }

    public void setValue(boolean value) {
        myValue = value;
    }

    public boolean isModified() {
        return myValue != myLoader.getAsBoolean();
    }

    public void apply() {
        if (isModified()) {
            myStorer.accept(myValue);
        }
    }

    public void reset() {
        myValue = myLoader.getAsBoolean();
    }
}
