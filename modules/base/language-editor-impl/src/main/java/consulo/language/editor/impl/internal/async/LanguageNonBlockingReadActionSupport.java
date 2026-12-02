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
package consulo.language.editor.impl.internal.async;

import consulo.annotation.component.ServiceImpl;
import consulo.application.constraint.ConstrainedExecution;
import consulo.application.internal.NonBlockingReadActionSupport;
import consulo.codeEditor.Editor;
import consulo.component.ComponentManager;
import consulo.document.Document;
import consulo.fileEditor.FileEditor;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.ModalityState;
import consulo.ui.ex.awt.UIUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Singleton;

/**
 * Dumb mode and document commits come from the project and PSI layers.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@Singleton
@ServiceImpl
public class LanguageNonBlockingReadActionSupport implements NonBlockingReadActionSupport {
    @Override
    public ConstrainedExecution.ContextConstraint inSmartMode(ComponentManager project) {
        return new InSmartMode((Project) project);
    }

    @Override
    public ConstrainedExecution.ContextConstraint withDocumentsCommitted(ComponentManager project, ModalityState modalityState) {
        return new WithDocumentsCommitted((Project) project, modalityState);
    }

    @Override
    public boolean isTooCommon(Object o) {
        return o instanceof PsiElement || o instanceof Document || o instanceof VirtualFile || o instanceof Editor || o instanceof FileEditor;
    }

    @Override
    public void dispatchUIEvents() {
        UIUtil.dispatchAllInvocationEvents();
    }
}
