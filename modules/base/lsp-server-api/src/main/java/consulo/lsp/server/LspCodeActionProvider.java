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
package consulo.lsp.server;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.codeEditor.Editor;
import consulo.ui.annotation.RequiredUIAccess;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Contributes code actions besides the intentions and the quick fixes: the refactorings, the generation of code. The
 * caret and the selection of the editor are at the range the client asks for, when the actions are collected and when
 * one is performed.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface LspCodeActionProvider {
    /**
     * @return a stable id, carried with the actions of the provider so the one performed finds its provider again
     */
    String getId();

    /**
     * @return the actions available at the caret and the selection of the editor
     */
    @RequiredUIAccess
    CompletableFuture<List<LspCodeAction>> collect(LspDocument document, Editor editor);

    /**
     * Performs the action with the key; what it changes reaches the client the way every change of the server does.
     *
     * @return the offset of a name the user renames right away - a variable a refactoring introduced under a
     * suggested name - or -1
     */
    @RequiredUIAccess
    int perform(LspDocument document, Editor editor, String key);
}
