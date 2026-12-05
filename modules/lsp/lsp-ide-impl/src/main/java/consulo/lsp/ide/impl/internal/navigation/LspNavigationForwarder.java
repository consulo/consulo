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
package consulo.lsp.ide.impl.internal.navigation;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicImpl;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.event.FileEditorNavigationListener;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.protocol.Position;
import consulo.navigation.OpenFileDescriptor;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shows the client where the server navigated to: an editor opened with the focus on the server - a gutter icon's
 * target, a declaration a quick fix created - is opened at the same place in the client, which shows the editors.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@TopicImpl(ComponentScope.PROJECT)
public class LspNavigationForwarder implements FileEditorNavigationListener {
    public static final String METHOD = "consulo/showDocument";

    private final Project myProject;
    private final LspClients myClients;

    @Inject
    public LspNavigationForwarder(Project project, LspClients clients) {
        myProject = project;
        myClients = clients;
    }

    @Override
    public void navigated(OpenFileDescriptor descriptor) {
        LspRequestContext context = myClients.find(myProject);
        if (context == null) {
            return;
        }

        VirtualFile file = descriptor.getFile();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("uri", LspLocations.toUri(file));
        Position position = toPosition(descriptor);
        if (position != null) {
            params.put("position", position);
        }
        context.notify(METHOD, params);
    }

    private static @Nullable Position toPosition(OpenFileDescriptor descriptor) {
        Document document = FileDocumentManager.getInstance().getDocument(descriptor.getFile());
        if (document == null) {
            return null;
        }
        int offset = descriptor.getOffset();
        if (offset >= 0) {
            return LspPositions.toPosition(document, Math.min(offset, document.getTextLength()));
        }
        int line = descriptor.getLine();
        if (line >= 0 && line < document.getLineCount()) {
            int lineStart = document.getLineStartOffset(line);
            int column = Math.max(0, descriptor.getColumn());
            return LspPositions.toPosition(document, Math.min(lineStart + column, document.getLineEndOffset(line)));
        }
        return null;
    }
}
