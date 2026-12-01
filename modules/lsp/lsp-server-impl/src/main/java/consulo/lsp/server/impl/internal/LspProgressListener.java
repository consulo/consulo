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
package consulo.lsp.server.impl.internal;

import org.jspecify.annotations.Nullable;

/**
 * Follows the background tasks of the platform, indexing among them.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface LspProgressListener {
    void started(String id, String title);

    /**
     * @param text       what the task is doing right now, null when it does not say
     * @param percentage how far the task is, from 0 to 100, or -1 when it cannot tell
     */
    void changed(String id, @Nullable String text, int percentage);

    void finished(String id);
}
