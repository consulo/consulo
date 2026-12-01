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
package consulo.execution.debug.impl.internal.lsp;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

/**
 * A request of the Debug Adapter Protocol, carried over the language server connection.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
public final class DapParams {
    /**
     * The debug session of the client the request is for
     */
    public String session = "";
    public String command = "";
    public @Nullable JsonObject arguments;
}
