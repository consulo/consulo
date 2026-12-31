/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.todo.impl.internal;

import consulo.application.ui.util.TodoPanelSettings;
import consulo.find.localize.FindLocalize;
import consulo.find.ui.ScopeChooserBox;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.content.Content;
import consulo.ui.layout.HorizontalLayout;

/**
 * @author irengrig
 * @since 2011-02-18
 */
public class ScopeBasedTodosPanel extends TodoPanel {
    private static final String SELECTED_SCOPE = "TODO_SCOPE";

    @RequiredUIAccess
    public ScopeBasedTodosPanel(Project project, TodoPanelSettings settings, Content content) {
        super(project, settings, false, content, new ScopeBasedTodosTreeBuilder(project));

        ProjectPropertiesComponent properties = ProjectPropertiesComponent.getInstance(project);
        ScopeChooserBox scopes = new ScopeChooserBox(
            project,
            ScopeChooserBox.OPT_SEARCH_RESULTS,
            properties.getValue(SELECTED_SCOPE),
            this
        );
        ScopeBasedTodosTreeBuilder builder = (ScopeBasedTodosTreeBuilder) getTreeBuilder();
        builder.setScope(scopes.getSelectedScope());
        scopes.getComponent().addValueListener(event -> {
            properties.setValue(SELECTED_SCOPE, scopes.getSelectedScopeName(), null);
            builder.setScope(scopes.getSelectedScope());
        });

        HorizontalLayout top = HorizontalLayout.create();
        top.add(Label.create(FindLocalize.findScopeLabel()));
        top.add(scopes.getComponent());
        top.paddingBuilder().allSet(Space.SMALL).apply();
        setTopComponent(top);
    }
}
