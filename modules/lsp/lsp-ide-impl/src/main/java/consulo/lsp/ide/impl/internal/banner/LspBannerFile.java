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

import consulo.lsp.server.LspDocument;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;

/**
 * The file a banner is for: a document the client has open on the server, or a file the client shows without the
 * server - one of a language the server does not support, which the banners are about most.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
record LspBannerFile(Project project, VirtualFile file) {
    static @Nullable LspBannerFile resolve(LspRequestContext context, @Nullable String uri) {
        if (uri == null) {
            return null;
        }

        LspDocument document = context.findDocument(uri);
        if (document != null) {
            return new LspBannerFile(document.getProject(), document.getFile());
        }

        Project project = context.findProject(uri);
        if (project == null || !uri.startsWith("file:")) {
            return null;
        }
        VirtualFile file;
        try {
            file = LocalFileSystem.getInstance().findFileByNioFile(Path.of(URI.create(uri)));
        }
        catch (IllegalArgumentException e) {
            return null;
        }
        return file == null ? null : new LspBannerFile(project, file);
    }
}
