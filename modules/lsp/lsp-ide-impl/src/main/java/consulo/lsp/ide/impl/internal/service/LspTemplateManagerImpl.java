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
import consulo.language.editor.impl.internal.template.TemplateManagerImpl;
import consulo.project.Project;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * Templates the server starts itself, as a quick fix creating a method does: nobody goes over their variables on the
 * server, so they are finished at once. A live template the user picks goes to the client as a snippet instead.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.LSP)
public class LspTemplateManagerImpl extends TemplateManagerImpl {
    @Inject
    public LspTemplateManagerImpl(Project project) {
        super(project);
    }

    @Override
    protected boolean isFinishedOnStart() {
        return true;
    }
}
