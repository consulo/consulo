// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.codeEditor.EditorSettings;
import consulo.codeEditor.LogicalPosition;
import consulo.codeEditor.SoftWrapModel;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.imaginary.ImaginaryEditor;
import consulo.codeEditor.impl.EmptySoftWrapModel;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.psi.PsiFile;

public class IntentionPreviewEditor extends ImaginaryEditor {
    private final EditorSettings mySettings;

    public IntentionPreviewEditor(PsiFile psiFileCopy, EditorSettings settings) {
        super(psiFileCopy.getProject(), psiFileCopy.getFileDocument());
        mySettings = settings;
    }

    @Override
    protected RuntimeException notImplemented() {
        return new IntentionPreviewUnsupportedOperationException();
    }

    @Override
    public boolean isViewer() {
        return true;
    }

    @Override
    public boolean isOneLineMode() {
        return false;
    }

    @Override
    public EditorSettings getSettings() {
        return mySettings;
    }

    @Override
    public boolean isCurrentPreviewEditor() {
        return IntentionPreviewUtils.getPreviewEditor() == this;
    }

    @Override
    public int logicalPositionToOffset(LogicalPosition pos) {
        int lineStart = getDocument().getLineStartOffset(pos.line);
        int lineEnd = getDocument().getLineEndOffset(pos.line);
        return Math.min(lineEnd, lineStart + pos.column);
    }

    @Override
    public VisualPosition logicalToVisualPosition(LogicalPosition logicalPos) {
        // No folding support: logicalPos is always the same as visual pos
        return new VisualPosition(logicalPos.line, logicalPos.column);
    }

    @Override
    public LogicalPosition visualToLogicalPosition(VisualPosition visiblePos) {
        return new LogicalPosition(visiblePos.line, visiblePos.column);
    }

    @Override
    public SoftWrapModel getSoftWrapModel() {
        return new EmptySoftWrapModel();
    }
}
