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
package consulo.codeEditor.internal;

import consulo.ui.Component;
import consulo.ui.ex.internal.UIInternalEx;
import consulo.ui.layout.PlaceholderLayout;

/**
 * A skeleton of a text editor: blocks in place of line numbers and text lines, which fade in and then pulse while
 * the component is shown. It is painted on the background color of the component.
 * <p>
 * It is a placeholder for an editor which is not ready yet, see {@link PlaceholderLayout}.
 * A frontend without a skeleton gives an empty component.
 *
 * @author VISTALL
 * @since 2026-12-07
 */
public final class EditorSkeleton {
    private EditorSkeleton() {
    }

    public static Component create() {
        return UIInternalEx.get()._Components_editorSkeleton();
    }
}
