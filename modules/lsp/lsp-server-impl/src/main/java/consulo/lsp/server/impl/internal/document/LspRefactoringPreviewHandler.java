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
package consulo.lsp.server.impl.internal.document;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.internal.ApplicationEx;
import consulo.language.editor.refactoring.internal.RefactoringPreview;
import consulo.language.editor.refactoring.internal.RefactoringPreviewHandler;
import consulo.localize.LocalizeValue;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import jakarta.inject.Inject;

import java.util.concurrent.CompletableFuture;

/**
 * A client has no usage view: the refactoring runs at once, and what it changes reaches the client as edits the user
 * confirms there, or rejects, in which case the server takes the text of the client back.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@ExtensionImpl(order = "first")
public class LspRefactoringPreviewHandler implements RefactoringPreviewHandler {
    /**
     * Set while a refactoring the user confirms runs: what it changes is pushed for confirmation, under this name.
     */
    public static final Key<LocalizeValue> CONFIRMATION = Key.create("LspRefactoringPreviewHandler.confirmation");

    private final Application myApplication;

    @Inject
    public LspRefactoringPreviewHandler(Application application) {
        myApplication = application;
    }

    /**
     * The refactoring runs as input, so the command it runs is not queued behind it. The confirmation stays set until the
     * refactoring is over, what it changes is sent to the client with it.
     */
    @RequiredUIAccess
    @Override
    public void preview(RefactoringPreview preview) {
        UIAccess uiAccess = UIAccess.current();
        Runnable refactor = () -> {
            myApplication.putUserData(CONFIRMATION, preview.getCommandName());
            CompletableFuture<Boolean> refactored;
            try {
                refactored = preview.refactor(preview.getUsages());
            }
            catch (Throwable e) {
                myApplication.putUserData(CONFIRMATION, null);
                throw e;
            }
            refactored.whenCompleteAsync((done, error) -> myApplication.putUserData(CONFIRMATION, null), uiAccess);
        };

        ApplicationEx application = (ApplicationEx) myApplication;
        if (application.isInsideInput()) {
            refactor.run();
        }
        else {
            application.runInput(uiAccess, refactor);
        }
    }
}
