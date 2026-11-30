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
import consulo.language.editor.impl.internal.parameterInfo.ParameterInfoState;
import consulo.language.editor.parameterInfo.UpdateParameterInfoContext;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.util.dataholder.UserDataHolderEx;
import org.jspecify.annotations.Nullable;

/**
 * Lets a handler find the parameter at an offset, into the same state the parameter info popup keeps.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
@SuppressWarnings("NullAway")
public class LspUpdateParameterInfoContext implements UpdateParameterInfoContext {
    private final Editor myEditor;
    private final Project myProject;
    private final PsiFile myFile;
    private final int myOffset;
    private final int myParameterListStart;
    private final ParameterInfoState myState;
    private final UserDataHolderEx myCustomContext = new UserDataHolderBase();

    private boolean myRemoved;

    public LspUpdateParameterInfoContext(
        Editor editor,
        Project project,
        PsiFile file,
        int offset,
        int parameterListStart,
        ParameterInfoState state
    ) {
        myEditor = editor;
        myProject = project;
        myFile = file;
        myOffset = offset;
        myParameterListStart = parameterListStart;
        myState = state;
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
    public void removeHint() {
        myRemoved = true;
    }

    public boolean isRemoved() {
        return myRemoved;
    }

    @Override
    public void setParameterOwner(PsiElement owner) {
        myState.setParameterOwner(owner);
    }

    @Override
    public @Nullable PsiElement getParameterOwner() {
        return myState.getParameterOwner();
    }

    @Override
    public void setHighlightedParameter(@Nullable Object parameter) {
        myState.setHighlighted(parameter);
    }

    @Override
    public @Nullable Object getHighlightedParameter() {
        return myState.getHighlighted();
    }

    @Override
    public void setCurrentParameter(int index) {
        myState.setCurrentParameterIndex(index);
    }

    @Override
    public boolean isUIComponentEnabled(int index) {
        return myState.isEnabled(index);
    }

    @Override
    public void setUIComponentEnabled(int index, boolean enabled) {
        myState.setEnabled(index, enabled);
    }

    @Override
    public int getParameterListStart() {
        return myParameterListStart;
    }

    @Override
    public Object[] getObjectsToView() {
        return myState.getObjects();
    }

    @Override
    public boolean isPreservedOnHintHidden() {
        return false;
    }

    @Override
    public void setPreservedOnHintHidden(boolean value) {
    }

    @Override
    public boolean isInnermostContext() {
        return true;
    }

    @Override
    public boolean isSingleParameterInfo() {
        return false;
    }

    @Override
    public UserDataHolderEx getCustomContext() {
        return myCustomContext;
    }
}
