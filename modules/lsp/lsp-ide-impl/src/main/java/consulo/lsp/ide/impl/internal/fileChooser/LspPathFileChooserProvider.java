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
package consulo.lsp.ide.impl.internal.fileChooser;

import consulo.annotation.component.ExtensionImpl;
import consulo.component.ComponentManager;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.fileChooser.provider.PathFileChooserProvider;
import consulo.lsp.ui.impl.internal.LspClientPrompter;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Chooses with the open dialog of the client: the client runs on the machine of the server, so its files are the local
 * ones. Other machines the client cannot browse, so only the local one is offered.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
@ExtensionImpl(id = LspPathFileChooserProvider.ID, order = "first")
public class LspPathFileChooserProvider implements PathFileChooserProvider {
    public static final String ID = "lsp-client";

    @Override
    public boolean isAvailable() {
        return LspUIAccess.INSTANCE.getPrompter() != null;
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<List<Path>> choose(FileChooserDescriptor descriptor, @Nullable ComponentManager project, @Nullable Path toSelect) {
        LspClientPrompter prompter = LspUIAccess.INSTANCE.getPrompter();
        if (prompter == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        boolean folders = descriptor.isChooseFolders();
        boolean files = descriptor.isChooseFiles() || descriptor.isChooseJars() || !folders;
        return prompter.showOpenDialog(
            descriptor.getTitle().get(),
            files,
            folders,
            descriptor.isChooseMultiple(),
            toSelect == null ? null : toSelect.toString()
        // the answer comes on the thread which reads the client, the caller goes on in the UI
        ).thenApplyAsync(chosen -> {
            List<Path> paths = new ArrayList<>(chosen.size());
            for (String path : chosen) {
                paths.add(Path.of(path));
            }
            return paths;
        }, LspUIAccess.INSTANCE);
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getName() {
        return "Client";
    }
}
