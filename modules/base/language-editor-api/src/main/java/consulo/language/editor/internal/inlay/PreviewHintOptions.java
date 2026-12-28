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
package consulo.language.editor.internal.inlay;

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * Lets a provider of parameter hints be asked with options which are not applied yet, for the preview of the settings.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public final class PreviewHintOptions {
    private static final ThreadLocal<@Nullable Map<String, Boolean>> ourOptions = new ThreadLocal<>();

    private PreviewHintOptions() {
    }

    /**
     * @return null when there is no preview, or it does not know the option
     */
    public static @Nullable Boolean get(String optionId) {
        Map<String, Boolean> options = ourOptions.get();
        return options == null ? null : options.get(optionId);
    }

    public static void runWith(Map<String, Boolean> options, Runnable runnable) {
        ourOptions.set(options);
        try {
            runnable.run();
        }
        finally {
            ourOptions.remove();
        }
    }
}
