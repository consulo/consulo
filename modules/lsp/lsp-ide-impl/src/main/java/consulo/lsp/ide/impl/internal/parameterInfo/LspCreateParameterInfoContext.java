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
package consulo.lsp.ide.impl.internal.parameterInfo;

import consulo.codeEditor.Editor;
import consulo.language.editor.parameterInfo.CreateParameterInfoContext;
import consulo.language.editor.parameterInfo.ParameterInfoHandler;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * Starts the parameter info of a handler without a popup: what the handler would show is kept instead.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@SuppressWarnings("NullAway")
public class LspCreateParameterInfoContext implements CreateParameterInfoContext {
    private final Editor myEditor;
    private final Project myProject;
    private final PsiFile myFile;
    private final int myOffset;

    private @Nullable Object[] myItems;
    private @Nullable Object myHighlightedElement;
    private @Nullable PsiElement myShownElement;
    private int myShownOffset = -1;

    public LspCreateParameterInfoContext(Editor editor, Project project, PsiFile file, int offset) {
        myEditor = editor;
        myProject = project;
        myFile = file;
        myOffset = offset;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public PsiFile getFile() {
        return myFile;
    }

    @Override
    public int getOffset() {
        return myOffset;
    }

    @Override
    public Editor getEditor() {
        return myEditor;
    }

    @Override
    public @Nullable Object[] getItemsToShow() {
        return myItems;
    }

    @Override
    public void setItemsToShow(Object[] items) {
        myItems = items;
    }

    @Override
    public void showHint(PsiElement element, int offset, ParameterInfoHandler handler) {
        myShownElement = element;
        myShownOffset = offset;
    }

    @Override
    public int getParameterListStart() {
        return -1;
    }

    @Override
    public @Nullable Object getHighlightedElement() {
        return myHighlightedElement;
    }

    @Override
    public void setHighlightedElement(@Nullable Object element) {
        myHighlightedElement = element;
    }

    public @Nullable PsiElement getShownElement() {
        return myShownElement;
    }

    public int getShownOffset() {
        return myShownOffset;
    }
}
