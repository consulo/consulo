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
package consulo.language.editor.impl.internal.structureView;

import consulo.dataContext.UiDataProvider;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author VISTALL
 * @since 2026-12-06
 */
class StructureViewBuilderImpl implements StructureViewFactory.Builder {
    final Project myProject;
    final @Nullable FileEditor myFileEditor;
    final StructureViewModel myTreeModel;
    final List<AnAction> myGroupByActions = new ArrayList<>();
    final List<UiDataProvider> myDataProviders = new ArrayList<>();
    boolean myShowRootNode = true;
    boolean myShowScrollToFromSourceActions = true;
    String myHelpId = "StructureView";

    StructureViewBuilderImpl(Project project, @Nullable FileEditor fileEditor, StructureViewModel treeModel) {
        myProject = project;
        myFileEditor = fileEditor;
        myTreeModel = treeModel;
    }

    @Override
    public StructureViewFactory.Builder showRootNode(boolean value) {
        myShowRootNode = value;
        return this;
    }

    @Override
    public StructureViewFactory.Builder showScrollToFromSourceActions(boolean value) {
        myShowScrollToFromSourceActions = value;
        return this;
    }

    @Override
    public StructureViewFactory.Builder addGroupByAction(AnAction action) {
        myGroupByActions.add(action);
        return this;
    }

    @Override
    public StructureViewFactory.Builder addDataProvider(UiDataProvider dataProvider) {
        myDataProviders.add(dataProvider);
        return this;
    }

    @Override
    public StructureViewFactory.Builder helpId(String helpId) {
        myHelpId = helpId;
        return this;
    }

    @Override
    @RequiredUIAccess
    public StructureView build() {
        return new UnifiedStructureViewComponent(this);
    }
}
