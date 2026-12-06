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
package consulo.lsp.ide.impl.internal.service;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.impl.internal.UnifiedPsiAwareFileEditorManagerImpl;
import consulo.language.editor.wolfAnalyzer.WolfTheProblemSolver;
import consulo.language.file.inject.VirtualFileWindow;
import consulo.language.psi.PsiManager;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.navigation.OpenFileDescriptor;
import consulo.project.Project;
import consulo.project.ui.wm.dock.DockManager;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The editors of the server, which the client shows: an editor opened with the focus on the server - a gutter icon's
 * target, a declaration a quick fix created - is opened at the same place in the client.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.UNIFIED | ComponentProfiles.LSP)
public class LspFileEditorManagerImpl extends UnifiedPsiAwareFileEditorManagerImpl {
    private static final String SHOW_DOCUMENT = "consulo/showDocument";

    private final LspClients myClients;

    @Inject
    public LspFileEditorManagerImpl(
        Application application,
        ApplicationConcurrency applicationConcurrency,
        Project project,
        PsiManager psiManager,
        Provider<WolfTheProblemSolver> problemSolver,
        DockManager dockManager,
        LspClients clients
    ) {
        super(application, applicationConcurrency, project, psiManager, problemSolver, dockManager);
        myClients = clients;
    }

    @Override
    @RequiredUIAccess
    public List<FileEditor> openEditor(OpenFileDescriptor descriptor, boolean focusEditor) {
        List<FileEditor> editors = super.openEditor(descriptor, focusEditor);
        // an injected file is opened as its host, by another call of this method
        if (focusEditor && !editors.isEmpty() && !(descriptor.getFile() instanceof VirtualFileWindow)) {
            showInClient(descriptor, editors);
        }
        return editors;
    }

    /**
     * What opens an editor often goes on changing its document, and starts a template in a later task: the client is told
     * once that is done and the client has the result, as it would otherwise open a text in between.
     */
    @RequiredUIAccess
    private void showInClient(OpenFileDescriptor descriptor, List<FileEditor> editors) {
        LspRequestContext context = myClients.find(getProject());
        if (context == null) {
            return;
        }

        String uri = LspLocations.toUri(descriptor.getFile());
        Editor editor = descriptor.getOffset() >= 0 || descriptor.getLine() >= 0 ? findTextEditor(editors) : null;
        UIAccess uiAccess = getProject().getUIAccess();
        // the second task runs after the one which was scheduled right after the editor was opened
        uiAccess.execute(() -> uiAccess.execute(() -> {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("uri", uri);
            if (editor != null && !editor.isDisposed()) {
                params.put("position", LspPositions.toPosition(editor.getDocument(), editor.getCaretModel().getOffset()));
            }
            context.whenEditsApplied().whenComplete((ignored, error) -> context.notify(SHOW_DOCUMENT, params));
        }));
    }

    private static @Nullable Editor findTextEditor(List<FileEditor> editors) {
        for (FileEditor fileEditor : editors) {
            if (fileEditor instanceof TextEditor textEditor) {
                return textEditor.getEditor();
            }
        }
        return null;
    }
}
