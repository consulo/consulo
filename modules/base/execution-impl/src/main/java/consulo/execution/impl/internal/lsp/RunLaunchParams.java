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
package consulo.execution.impl.internal.lsp;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

/**
 * {@code consulo/runLaunch}: a launch the client keeps, to run as it is there.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public final class RunLaunchParams {
    /**
     * A document of the project the launch runs in - the one it was run from.
     */
    public @Nullable String uri;

    /**
     * The entry of the launch, its place - if it has one - told as a uri.
     */
    public @Nullable JsonObject launch;
}
