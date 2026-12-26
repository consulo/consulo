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
package consulo.language.codeStyle.internal.state;

import consulo.language.codeStyle.CodeStyleSettings;
import org.jspecify.annotations.Nullable;

/**
 * Remembers what the settings were loaded from. As long as nobody changes them the same state is saved again, so a file is not
 * rewritten only because it has an option which is not needed, or the word for a value was another one.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class LoadedSchemeState {
    private @Nullable CodeStyleSchemeState myLoaded;
    private @Nullable CodeStyleSchemeState myUnchanged;

    /**
     * @param settings new ones, or a copy of the ones of the parent scheme
     */
    public synchronized void load(CodeStyleSettings settings, CodeStyleSchemeState state) {
        settings.loadState(state);
        myLoaded = state;
        myUnchanged = settings.getState();
    }

    public synchronized CodeStyleSchemeState getState(CodeStyleSettings settings) {
        CodeStyleSchemeState state = settings.getState();
        return myLoaded != null && state.hasSameSettings(myUnchanged) ? myLoaded : state;
    }
}
