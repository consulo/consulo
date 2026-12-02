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
package consulo.externalSystem.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.externalSystem.autoimport.ExternalSystemProjectListener;
import consulo.externalSystem.autoimport.ExternalSystemProjectTracker;
import consulo.externalSystem.autoimport.ExternalSystemRefreshStatus;
import consulo.logging.Logger;
import consulo.lsp.server.LspProjectListener;
import consulo.project.Project;
import jakarta.inject.Inject;

/**
 * Nothing saves a project of the server on its own - there is no frame to leave, no autosave - so what a reload of its
 * builds imported is saved once the reload finishes, together with the state of the tracker which tells the next
 * opening that the project is up to date.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@ExtensionImpl
public class LspSaveAfterReloadListener implements LspProjectListener {
    private static final Logger LOG = Logger.getInstance(LspSaveAfterReloadListener.class);

    private final Application myApplication;

    @Inject
    public LspSaveAfterReloadListener(Application application) {
        myApplication = application;
    }

    @Override
    public void projectOpened(Project project) {
        ExternalSystemProjectTracker.getInstance(project).subscribe(new ExternalSystemProjectListener() {
            @Override
            public void onProjectReloadFinish(ExternalSystemRefreshStatus status) {
                if (status != ExternalSystemRefreshStatus.SUCCESS || project.isDisposed()) {
                    return;
                }
                myApplication.saveAllWithProgress(project.getUIAccess()).whenComplete((result, error) -> {
                    if (error != null) {
                        LOG.warn("The project was not saved after a reload: " + project.getName(), error);
                    }
                });
            }
        }, project);
    }
}
