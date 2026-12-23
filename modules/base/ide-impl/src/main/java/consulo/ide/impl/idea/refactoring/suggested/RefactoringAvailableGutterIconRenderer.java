// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.ide.impl.idea.refactoring.suggested;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorGutterComponentEx;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.RelativePoint2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPlaces;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

public class RefactoringAvailableGutterIconRenderer extends GutterIconRenderer {
    private final LocalizeValue myTooltip;

    public RefactoringAvailableGutterIconRenderer(LocalizeValue tooltip) {
        myTooltip = tooltip;
    }

    @Override
    public Image getIcon() {
        return PlatformIconGroup.gutterSuggestedrefactoringbulb();
    }

    @Override
    public LocalizeValue getTooltipValue() {
        return myTooltip;
    }

    @Override
    public boolean isNavigateAction() {
        return true;
    }

    @Override
    public Alignment getAlignment() {
        return Alignment.RIGHT;
    }

    @Override
    public AnAction getClickAction() {
        return new AnAction() {
            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                Project project = e.getRequiredData(Project.KEY);
                Editor editor = e.getRequiredData(Editor.KEY);

                EditorGutterComponentEx gutterComponent = ((EditorEx) editor).getGutterComponentEx();
                RelativePoint2D anchor = gutterComponent.getIconCenter(RefactoringAvailableGutterIconRenderer.this);

                PerformSuggestedRefactoring.performSuggestedRefactoring(
                    project,
                    editor,
                    anchor,
                    true,
                    ActionPlaces.EDITOR_GUTTER
                );
            }
        };
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this;
    }

    @Override
    public int hashCode() {
        return 0;
    }
}
