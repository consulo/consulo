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
package consulo.execution.coverage.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.localize.LocalizeValue;
import consulo.project.ui.view.tree.AbstractTreeNode;
import org.jspecify.annotations.Nullable;

/**
 * A column of the coverage view, next to the names of the elements.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public interface CoverageViewColumn {
    LocalizeValue getHeader();

    /**
     * Called on a background thread.
     *
     * @return {@code null} leaves the cell empty
     */
    @RequiredReadAction
    @Nullable CoverageRatio getValue(AbstractTreeNode node);
}
