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
package consulo.lsp.server.impl.internal.highlight;

import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.lsp.server.impl.internal.protocol.Diagnostic;

import java.util.List;

/**
 * What the analysis of a document found, and the version of the document it was found for.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspHighlightResult {
    private final int myVersion;
    private final List<HighlightInfo> myInfos;
    private final List<Diagnostic> myDiagnostics;

    public LspHighlightResult(int version, List<HighlightInfo> infos, List<Diagnostic> diagnostics) {
        myVersion = version;
        myInfos = infos;
        myDiagnostics = diagnostics;
    }

    public List<Diagnostic> getDiagnostics() {
        return myDiagnostics;
    }

    public int getVersion() {
        return myVersion;
    }

    public List<HighlightInfo> getInfos() {
        return myInfos;
    }
}
