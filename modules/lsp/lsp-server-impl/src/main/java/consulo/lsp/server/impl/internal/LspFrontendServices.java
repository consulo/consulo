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
 * What the frontend supplies to the server, for the parts which are built outside of the API modules. Each one may be
 * missing, the feature behind it answers nothing then.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public record LspFrontendServices(
    @Nullable LspImageExporter imageExporter,
    @Nullable LspUsageHighlighter usageHighlighter,
    @Nullable LspProgressSource progressSource,
    @Nullable LspSignatureHelper signatureHelper,
    @Nullable LspClientAttacher clientAttacher
) {
    public static final LspFrontendServices NONE = new LspFrontendServices(null, null, null, null, null);
}
