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
package consulo.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.project.ui.view.tree.AbstractTreeNode;

import java.util.List;

/**
 * Changes what is shown below a group of bookmarks. Every provider gets the nodes from the one before it.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtensionAPI(ComponentScope.PROJECT)
public interface BookmarkGroupingProvider {
    /**
     * @param nodes the nodes of the bookmarks of one group
     */
    @RequiredReadAction
    List<AbstractTreeNode<?>> prepareGroup(List<AbstractTreeNode<?>> nodes);
}
