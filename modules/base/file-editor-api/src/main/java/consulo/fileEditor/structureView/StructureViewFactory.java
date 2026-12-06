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
package consulo.fileEditor.structureView;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.dataContext.UiDataProvider;
import consulo.fileEditor.FileEditor;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import org.jspecify.annotations.Nullable;

/**
 * Creates the standard structure view. The view itself is not a part of the api: what a file type adds to it is told to the
 * {@link Builder}.
 */
@ServiceAPI(ComponentScope.PROJECT)
public abstract class StructureViewFactory {
    public static StructureViewFactory getInstance(Project project) {
        return project.getInstance(StructureViewFactory.class);
    }

    /**
     * @param fileEditor the editor the view is linked to
     * @param treeModel  the data the view shows, disposed with the view
     */
    public abstract Builder newBuilder(@Nullable FileEditor fileEditor, StructureViewModel treeModel);

    public interface Builder {
        /**
         * Whether the root of the model is a row of the tree, {@code true} by default.
         */
        Builder showRootNode(boolean value);

        /**
         * Whether the toolbar has the toggles which scroll the editor to the selected element, and the view to the element at the
         * caret. {@code true} by default; a view without them never scrolls on its own, whatever is set for the others.
         */
        Builder showScrollToFromSourceActions(boolean value);

        /**
         * Adds an action to the toolbar, after the groupers of the model. The action finds the view it is called for by
         * {@link StructureView#KEY}.
         */
        Builder addGroupByAction(AnAction action);

        /**
         * Adds to the data the actions called on the view get, as the file it shows.
         */
        Builder addDataProvider(UiDataProvider dataProvider);

        Builder helpId(String helpId);

        @RequiredUIAccess
        StructureView build();
    }
}
