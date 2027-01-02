/*
 * Copyright 2013-2027 consulo.io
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
package consulo.language.editor.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * The place an {@link IntentionTool} is asked for.
 * 
 * @param editor the editor of {@code file}, null if there is no editor
 * @param file   the file, the injected one for a place inside an injection
 * @param offset the caret offset in {@code file}
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public record IntentionContext(Project project, @Nullable Editor editor, PsiFile file, int offset) {
    /**
     * @return the leaf at the offset
     */
    @RequiredReadAction
    public @Nullable PsiElement findLeaf() {
        return file.findElementAt(offset);
    }
}
