/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInspection.actions;

import consulo.annotation.component.ActionImpl;
import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.document.FileDocumentManager;
import consulo.ide.impl.base.BaseShowSettingsUtil;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.idea.codeInspection.ex.InspectionContextManager;
import consulo.ide.impl.ui.app.impl.settings.UnifiedSingleConfigurableEditor;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.impl.action.BaseAnalysisAction;
import consulo.language.editor.impl.internal.inspection.InspectionManagerImpl;
import consulo.language.editor.impl.internal.inspection.setting.IDEInspectionToolsConfigurable;
import consulo.language.editor.impl.internal.inspection.setting.InspectionToolsConfigurable;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.*;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.editor.ui.scope.BaseAnalysisActionDialog;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@ActionImpl(id = "InspectCode")
public class CodeInspectionAction extends BaseAnalysisAction {
    private GlobalInspectionContextImpl myGlobalInspectionContext = null;
    protected InspectionProfile myExternalProfile = null;

    @Inject
    public CodeInspectionAction() {
        this(
            ActionLocalize.actionInspectcodeText(),
            ActionLocalize.actionInspectcodeDescription(),
            InspectionLocalize.inspectionActionTitle(),
            InspectionLocalize.inspectionActionNoun()
        );
    }

    public CodeInspectionAction(
        LocalizeValue text,
        LocalizeValue description,
        LocalizeValue title,
        LocalizeValue analysisNoon
    ) {
        super(text, description, title, analysisNoon);
    }

    @Override
    @RequiredUIAccess
    protected void analyze(Project project, AnalysisScope scope) {
        try {
            runInspections(project, scope);
        }
        finally {
            myGlobalInspectionContext = null;
            myExternalProfile = null;
        }
    }

    protected void runInspections(Project project, AnalysisScope scope) {
        scope.setSearchInLibraries(false);
        FileDocumentManager.getInstance().saveAllDocuments();
        GlobalInspectionContextImpl inspectionContext = getGlobalInspectionContext(project);
        inspectionContext.setExternalProfile(myExternalProfile);
        inspectionContext.setCurrentScope(scope);
        inspectionContext.doInspections(scope);
    }

    private GlobalInspectionContextImpl getGlobalInspectionContext(Project project) {
        if (myGlobalInspectionContext == null) {
            myGlobalInspectionContext = InspectionContextManager.getInstance(project).createContext();
        }
        return myGlobalInspectionContext;
    }

    @Override
    protected String getHelpTopic() {
        return "reference.dialogs.inspection.scope";
    }

    @Override
    @RequiredUIAccess
    protected void canceled() {
        super.canceled();
        myGlobalInspectionContext = null;
    }

    @Override
    @RequiredUIAccess
    protected void extendMainLayout(BaseAnalysisActionDialog dialog, VerticalLayout layout, Project project, Disposable uiDisposable) {
        dialog.setAnalyzeInjectedCode(true);

        MutableFlatDataModel<InspectionProfile> model = FlatDataModel.of(List.of());
        ComboBox<InspectionProfile> profiles = ComboBox.create(model);
        profiles.setRenderer((renderer, renderItem) -> {
            InspectionProfile profile = renderItem.getValue();
            if (profile != null) {
                renderer.append(profile.getName());
                renderer.withIcon(PlatformIconGroup.generalGearplain());
            }
        });

        DockLayout dockLayout = DockLayout.create();
        dockLayout.left(Label.create(InspectionLocalize.inspectionProfileLabel()));
        dockLayout.center(profiles);
        layout.add(dockLayout);

        InspectionManagerImpl manager = (InspectionManagerImpl) InspectionManager.getInstance(project);
        InspectionProfileManager profileManager = InspectionProfileManager.getInstance();
        InspectionProjectProfileManager projectProfileManager = InspectionProjectProfileManager.getInstance(project);
        reloadProfiles(profiles, model, profileManager, projectProfileManager, manager);

        Hyperlink hyperlink = Hyperlink.create(
            IdeLocalize.buttonConfigureE(),
            event -> {
                IDEInspectionToolsConfigurable errorConfigurable = createConfigurable(projectProfileManager, profileManager);
                InspectionProfile selectedProfile = profiles.getValue();
                MySingleConfigurableEditor editor = new MySingleConfigurableEditor(errorConfigurable, manager);

                CompletableFuture<DialogValue> result = Application.get()
                    .getInstance(DialogService.class)
                    .build(layout, editor)
                    .showAsync();
                if (selectedProfile != null) {
                    project.getUIAccess().execute(
                        () -> editor.runAdvancedInitialization(() -> errorConfigurable.selectProfile(selectedProfile))
                    );
                }
                result.whenCompleteAsync((value, error) -> {
                    if (error == null) {
                        reloadProfiles(profiles, model, profileManager, projectProfileManager, manager);
                    }
                    else {
                        //if profile was disabled and cancel after apply was pressed
                        InspectionProfile profile = profiles.getValue();
                        boolean canExecute = profile != null && profile.isExecutable(project);
                        dialog.setOKActionEnabled(canExecute);
                    }
                }, project.getUIAccess());
            }
        );

        dockLayout.right(hyperlink);

        profiles.addValueListener(event -> {
            myExternalProfile = profiles.getValue();
            boolean canExecute = myExternalProfile != null && myExternalProfile.isExecutable(project);
            dialog.setOKActionEnabled(canExecute);
            if (canExecute) {
                manager.setProfile(myExternalProfile.getName());
            }
        });

        InspectionProfile profile = profiles.getValue();
        dialog.setOKActionEnabled(profile != null && profile.isExecutable(project));
    }

    protected IDEInspectionToolsConfigurable createConfigurable(
        InspectionProjectProfileManager projectProfileManager,
        InspectionProfileManager profileManager
    ) {
        return new IDEInspectionToolsConfigurable(Application.get(), projectProfileManager, profileManager);
    }

    @RequiredUIAccess
    private void reloadProfiles(
        ComboBox<InspectionProfile> profiles,
        MutableFlatDataModel<InspectionProfile> model,
        InspectionProfileManager inspectionProfileManager,
        InspectionProjectProfileManager inspectionProjectProfileManager,
        InspectionManagerImpl inspectionManager
    ) {
        InspectionProfile selectedProfile = getGlobalInspectionContext(inspectionManager.getProject()).getCurrentProfile();

        List<InspectionProfile> resultItems = new ArrayList<>();
        fillModel(inspectionProfileManager, resultItems);
        fillModel(inspectionProjectProfileManager, resultItems);
        model.replaceAll(resultItems);
        profiles.setValue(selectedProfile);
    }

    private static void fillModel(BaseInspectionProfileManager inspectionProfileManager, List<InspectionProfile> model) {
        for (InspectionProfile profile : inspectionProfileManager.getProfiles()) {
            model.add(profile);
        }
    }

    private static class MySingleConfigurableEditor extends UnifiedSingleConfigurableEditor {
        private final InspectionManagerImpl myManager;

        private MySingleConfigurableEditor(InspectionToolsConfigurable configurable, InspectionManagerImpl manager) {
            super(configurable, configurable.getDisplayName(), BaseShowSettingsUtil.createDimensionKey(configurable));
            myManager = manager;
        }

        @Override
        @RequiredUIAccess
        public boolean canHandle(AnAction action, @Nullable DialogValue value) {
            if (action instanceof DialogOkAction
                && ((InspectionToolsConfigurable) getConfigurable()).getSelectedObject() instanceof InspectionProfile profile) {
                myManager.setProfile(profile.getName());
            }
            return super.canHandle(action, value);
        }
    }
}
