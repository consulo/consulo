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
package consulo.language.editor.impl.internal.inspection;

import consulo.application.ReadAction;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.scope.dialog.ModelScopeItem;
import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.language.editor.ui.scope.AnalysisUIOptions;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

import java.util.List;
import java.util.function.Consumer;

/**
 * Asks for the scope of an inspection which is started from a file.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public final class InspectionScopeChooser {
    private record DialogData(AnalysisScope scope, List<ModelScopeItem> items) {
    }

    private InspectionScopeChooser() {
    }

    /**
     * @param consumer gets the scope on the UI thread, it is not called if the user cancels
     */
    public static void chooseScope(Project project, PsiFile file, @RequiredUIAccess Consumer<AnalysisScope> consumer) {
        ReadAction.nonBlocking(() -> {
                VirtualFile virtualFile = file.getVirtualFile();
                AnalysisScope scope = file.isPhysical() || virtualFile == null || !virtualFile.isInLocalFileSystem()
                    ? new AnalysisScope(project)
                    : new AnalysisScope(file);
                return new DialogData(scope, BaseAnalysisActionDialog.standardItems(project, scope, file.getModule(), file));
            })
            .expireWith(project)
            .expireWhen(() -> !file.isValid())
            .submitDefault()
            .onSuccess(data -> project.getUIAccess().give(() -> showDialog(project, data, consumer)));
    }

    @RequiredUIAccess
    private static void showDialog(Project project, DialogData data, Consumer<AnalysisScope> consumer) {
        BaseAnalysisActionDialog dialog = new BaseAnalysisActionDialog(
            AnalysisScopeLocalize.specifyAnalysisScope(InspectionLocalize.inspectionActionTitle()),
            AnalysisScopeLocalize.analysisScopeTitle(InspectionLocalize.inspectionActionNoun()),
            project,
            data.items(),
            AnalysisUIOptions.getInstance(project),
            true
        );
        dialog.showAsync(data.scope(), consumer);
    }
}
