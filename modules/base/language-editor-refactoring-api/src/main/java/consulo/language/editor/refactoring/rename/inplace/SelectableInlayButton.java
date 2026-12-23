// Copyright 2000-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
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
package consulo.language.editor.refactoring.rename.inplace;

import consulo.codeEditor.ContentInlayRenderer;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayContent;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A button which is one of three presentations: the default one, the active one while it is selected, and the hovered
 * one. A click selects it. The frontend draws the hover and the hand cursor itself, so what the hovered presentation
 * adds is what is shown on hover - its tooltip.
 */
public class SelectableInlayButton implements SelectableInlayPresentation {
    private final ContentInlayRenderer myDefault;
    private final ContentInlayRenderer myActive;
    private final ContentInlayRenderer myHovered;

    private final List<SelectionListener> mySelectionListeners = new ArrayList<>();

    private boolean mySelected;

    public SelectableInlayButton(ContentInlayRenderer defaultPresentation, ContentInlayRenderer active, ContentInlayRenderer hovered) {
        myDefault = defaultPresentation;
        myActive = active;
        myHovered = hovered;
    }

    @Override
    public boolean isSelected() {
        return mySelected;
    }

    @Override
    @RequiredUIAccess
    public void setSelected(boolean selected) {
        mySelected = selected;
        for (SelectionListener listener : List.copyOf(mySelectionListeners)) {
            listener.selectionChanged(selected);
        }
    }

    @Override
    public void addSelectionListener(SelectionListener listener) {
        mySelectionListeners.add(listener);
    }

    private ContentInlayRenderer getDelegate() {
        return mySelected ? myActive : myDefault;
    }

    @Override
    public InlayContent getContent(Inlay<?> inlay) {
        return getDelegate().getContent(inlay);
    }

    @Override
    public boolean hasClickAction(Inlay<?> inlay, int segmentIndex) {
        return true;
    }

    @Override
    public boolean hasPlainClickAction(Inlay<?> inlay, int segmentIndex) {
        return true;
    }

    @Override
    public LocalizeValue getTooltip(Inlay<?> inlay, int segmentIndex) {
        return (mySelected ? myActive : myHovered).getTooltip(inlay, segmentIndex);
    }

    @Override
    public @Nullable String getContextMenuGroupId(Inlay<?> inlay) {
        return getDelegate().getContextMenuGroupId(inlay);
    }

    @Override
    @RequiredUIAccess
    public void handleClick(Inlay<?> inlay, int segmentIndex, EditorMouseEvent event, boolean controlDown) {
        getDelegate().handleClick(inlay, segmentIndex, event, controlDown);
        setSelected(true);
    }
}
