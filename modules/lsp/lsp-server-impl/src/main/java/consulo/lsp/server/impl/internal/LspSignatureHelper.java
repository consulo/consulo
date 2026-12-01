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

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.impl.internal.protocol.SignatureHelp;
import org.jspecify.annotations.Nullable;

/**
 * Finds what the parameter info of the editor would show at an offset. Building it lives with the parameter info
 * popup, outside of the API modules, so the frontend supplies this.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface LspSignatureHelper {
    /**
     * @param editor an editor of the file, with the caret at the offset
     * @return the signatures, null when the offset is inside no call
     */
    @RequiredReadAction
    @Nullable SignatureHelp find(Editor editor, PsiFile file, int offset);
}
