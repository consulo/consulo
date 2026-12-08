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
package consulo.lsp.server.impl.internal.protocol;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A file type of the server, as the client needs it to tell such files apart and draw them.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class FileTypeInfo {
    public String id = "";
    public String name = "";
    // the language of its files, none when the server knows nothing but the text of them
    public @Nullable String language;
    public List<String> extensions = new ArrayList<>();
    public List<String> filenames = new ArrayList<>();
    public List<String> patterns = new ArrayList<>();
    public @Nullable String iconLight;
    public @Nullable String iconDark;
}
