/*
 * Copyright 2013-2022 consulo.io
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
package consulo.language.editor.inject;

import com.uber.nullaway.annotations.Contract;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2022-04-20
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface InjectedEditorManager {
    static InjectedEditorManager getInstance(Project project) {
        return project.getInstance(InjectedEditorManager.class);
    }

    /**
     * Starts opening of the editor of the file (the injected one, if the file is injected). Must be called on UI thread,
     * the future is completed on UI thread too.
     */
    CompletableFuture<@Nullable Editor> openEditorForAsync(PsiFile file);

    /**
     * Invocation of this method on uncommitted {@code file} can lead to unexpected results, including throwing an exception!
     */
    @Contract("null,_,_->null;!null,_,_->!null")
    Editor getEditorForInjectedLanguageNoCommit(@Nullable Editor editor, @Nullable PsiFile file, int offset);

    /**
     * Invocation of this method on uncommitted {@code file} can lead to unexpected results, including throwing an exception!
     */
    Editor getEditorForInjectedLanguageNoCommit(@Nullable Editor editor, @Nullable Caret caret, @Nullable PsiFile file);

    /**
     * Invocation of this method on uncommitted {@code file} can lead to unexpected results, including throwing an exception!
     */
    @Contract("null,_->null;!null,_->!null")
    Editor getEditorForInjectedLanguageNoCommit(@Nullable Editor editor, @Nullable PsiFile file);

    Editor getInjectedEditorForInjectedFile(Editor hostEditor, @Nullable PsiFile injectedFile);

    Caret getCaretForInjectedLanguageNoCommit(@Nullable Caret caret, @Nullable PsiFile file);
}
