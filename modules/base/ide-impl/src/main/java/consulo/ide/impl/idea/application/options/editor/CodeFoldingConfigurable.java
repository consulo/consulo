/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options.editor;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.application.localize.ApplicationLocalize;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.impl.EditorSettingsExternalizable;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.SimpleConfigurableByProperties;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.language.editor.folding.CodeFoldingManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author yole
 */
@ExtensionImpl
public class CodeFoldingConfigurable extends SimpleConfigurableByProperties implements Configurable, ApplicationConfigurable {
    @Override
    public String getId() {
        return "editor.preferences.folding";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return ApplicationLocalize.groupCodeFolding();
    }

    @Override
    public String getHelpTopic() {
        return "reference.settingsdialog.IDE.editor.code.folding";
    }

    @Override
    @RequiredUIAccess
    protected Component createLayout(PropertyBuilder propertyBuilder, Disposable uiDisposable) {
        VerticalLayout verticalLayout = VerticalLayout.create();

        CheckBox outlineBox = CheckBox.create(ApplicationLocalize.checkboxShowCodeFoldingOutline());
        verticalLayout.add(outlineBox);
        EditorSettingsExternalizable externalizable = EditorSettingsExternalizable.getInstance();
        propertyBuilder.add(outlineBox, externalizable::isFoldingOutlineShown, externalizable::setFoldingOutlineShown);
        return verticalLayout;
    }

    @Override
    protected void afterApply() {
        super.afterApply();

        List<Pair<Editor, Project>> toUpdate = new ArrayList<>();
        for (Editor editor : EditorFactory.getInstance().getAllEditors()) {
            Project project = editor.getProject();
            if (project != null && !project.isDefault()) {
                toUpdate.add(Pair.create(editor, project));
            }
        }

        Application.get().invokeLater(
            () -> {
                for (Pair<Editor, Project> each : toUpdate) {
                    if (each.second == null || each.second.isDisposed()) {
                        continue;
                    }
                    CodeFoldingManager foldingManager = CodeFoldingManager.getInstance(each.second);
                    if (foldingManager != null) {
                        foldingManager.buildInitialFoldings(each.first);
                    }
                }
                EditorFactory.getInstance().refreshAllEditors();
            },
            IdeaModalityState.nonModal()
        );
    }
}
