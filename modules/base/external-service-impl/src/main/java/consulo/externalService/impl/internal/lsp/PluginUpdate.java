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
package consulo.externalService.impl.internal.lsp;

import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-11-30
 */
public final class PluginUpdate {
    public String id = "";
    public String name = "";
    /**
     * The installed version, or null for a plugin a newer version needs which is not installed
     */
    public @Nullable String currentVersion;
    public @Nullable String version;
    public @Nullable String iconLight;
    public @Nullable String iconDark;
}
