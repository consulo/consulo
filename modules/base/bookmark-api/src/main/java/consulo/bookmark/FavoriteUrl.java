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
package consulo.bookmark;

import org.jspecify.annotations.Nullable;

/**
 * An element of a list of favorites as it was saved, it is given to the providers once to make a bookmark of it.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public record FavoriteUrl(String type, String url, @Nullable String moduleName) {
    public static final String TYPE_DIRECTORY = "directory";
    public static final String TYPE_MODULE_GROUP = "module_group";
    public static final String TYPE_MODULE = "module";
    public static final String TYPE_PSI_FILE = "psiFile";
}
