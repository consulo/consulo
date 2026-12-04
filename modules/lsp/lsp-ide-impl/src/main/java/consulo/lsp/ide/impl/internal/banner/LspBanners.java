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
package consulo.lsp.ide.impl.internal.banner;

import consulo.annotation.access.RequiredReadAction;
import consulo.fileEditor.EditorNotificationBuilder;
import consulo.fileEditor.EditorNotificationProvider;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * Builds the banners the providers give an editor of a file - on the client they are the lenses of its first line.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public final class LspBanners {
    private static final Logger LOG = Logger.getInstance(LspBanners.class);

    private LspBanners() {
    }

    /**
     * Gives each banner of the file with the id of its provider.
     */
    @RequiredReadAction
    public static void collect(Project project, VirtualFile file, BiConsumer<String, LspBanner> consumer) {
        FileEditor fileEditor = FileEditorManager.getInstance(project).getSelectedEditor(file);
        if (fileEditor == null) {
            return;
        }
        project.getExtensionPoint(EditorNotificationProvider.class).forEachExtensionSafe(provider -> {
            LspBanner banner = build(provider, file, fileEditor);
            if (banner != null && !banner.getText().get().isBlank()) {
                consumer.accept(provider.getId(), banner);
            }
        });
    }

    /**
     * @return the banner the provider of the id gives the file now, or null when it gives none
     */
    @RequiredReadAction
    public static @Nullable LspBanner find(Project project, VirtualFile file, String providerId) {
        FileEditor fileEditor = FileEditorManager.getInstance(project).getSelectedEditor(file);
        if (fileEditor == null) {
            return null;
        }
        EditorNotificationProvider provider = project.getExtensionPoint(EditorNotificationProvider.class)
            .findFirstSafe(candidate -> providerId.equals(candidate.getId()));
        return provider == null ? null : build(provider, file, fileEditor);
    }

    @RequiredReadAction
    private static @Nullable LspBanner build(EditorNotificationProvider provider, VirtualFile file, FileEditor fileEditor) {
        try {
            EditorNotificationBuilder built = provider.buildNotification(file, fileEditor, LspBanner::new);
            return built instanceof LspBanner banner ? banner : null;
        }
        catch (Exception e) {
            LOG.warn("The banner of " + provider.getId() + " for " + file + " failed", e);
            return null;
        }
    }
}
