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

import java.util.List;

/**
 * The answer to {@code textDocument/diagnostic}: the problems of the document, or that the result the client has is
 * still the current one.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public final class DocumentDiagnosticReport {
    public static final String FULL = "full";
    public static final String UNCHANGED = "unchanged";

    public String kind = FULL;
    public @Nullable String resultId;
    // left out of an unchanged report
    public @Nullable List<Diagnostic> items;

    public static DocumentDiagnosticReport full(@Nullable String resultId, List<Diagnostic> items) {
        DocumentDiagnosticReport report = new DocumentDiagnosticReport();
        report.resultId = resultId;
        report.items = items;
        return report;
    }

    public static DocumentDiagnosticReport unchanged(String resultId) {
        DocumentDiagnosticReport report = new DocumentDiagnosticReport();
        report.kind = UNCHANGED;
        report.resultId = resultId;
        return report;
    }
}
