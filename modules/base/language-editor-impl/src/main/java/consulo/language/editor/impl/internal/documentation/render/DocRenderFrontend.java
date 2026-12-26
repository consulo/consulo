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
package consulo.language.editor.impl.internal.documentation.render;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * What a frontend does on its own for rendered documentation comments.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface DocRenderFrontend {
    static DocRenderFrontend getInstance() {
        return Application.get().getInstance(DocRenderFrontend.class);
    }

    DocRenderer createRenderer(DocRenderItem item);

    /**
     * Whether the gutter icon of a comment is only there while the pointer is over the comment.
     */
    boolean isGutterIconShownOnHover();

    /**
     * Called when the first comment of an editor gets its item.
     */
    @RequiredUIAccess
    default void install(Editor editor, Disposable parentDisposable) {
    }

    /**
     * The colours or the style changed, whatever is kept for the editor is out of date.
     */
    @RequiredUIAccess
    default void clearCaches(Editor editor) {
    }
}
