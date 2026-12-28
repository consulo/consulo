// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.configurable.Configurable;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.impl.internal.codeVision.CodeVisionPassFactory;
import consulo.language.editor.impl.internal.inlay.DeclarativeInlayHintsPassFactory;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

@ExtensionImpl
public class InlaySettingsConfigurable implements SearchableConfigurable, Configurable.NoScroll, ProjectConfigurable {
    public static final String ID = "inlay.hints";

    private final Application myApplication;
    private final Project myProject;
    private final ProjectManager myProjectManager;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;
    private final DialogService myDialogService;

    private @Nullable InlaySettingsPanel myPanel;

    @Inject
    public InlaySettingsConfigurable(
        Application application,
        Project project,
        ProjectManager projectManager,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        DialogService dialogService
    ) {
        myApplication = application;
        myProject = project;
        myProjectManager = projectManager;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
        myDialogService = dialogService;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        InlaySettingsPanel panel =
            new InlaySettingsPanel(myApplication, myProject, myEditorBoxBuilderFactory, myDialogService, uiDisposable);
        myPanel = panel;
        return panel.getComponent();
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedUIComponent() {
        return myPanel == null ? null : myPanel.getPreferredFocusedComponent();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return myPanel != null && myPanel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() {
        if (myPanel == null) {
            return;
        }

        myPanel.apply();
        DeclarativeInlayHintsPassFactory.resetModificationStamp();
        CodeVisionPassFactory.resetModificationStamp();
        for (Project project : myProjectManager.getOpenProjects()) {
            DaemonCodeAnalyzer.getInstance(project).restart();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        if (myPanel != null) {
            myPanel.reset();
        }
    }

    @Override
    public @Nullable Runnable enableSearch(String option) {
        return myPanel == null ? null : myPanel.enableSearch(option);
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myPanel = null;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageEditorLocalize.settingsInlayHintsPanelName();
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public String getHelpTopic() {
        return "settings.inlays";
    }
}
