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
package consulo.headless.ide.impl.editor;

import consulo.codeEditor.impl.CodeEditorBase;
import consulo.codeEditor.impl.CodeEditorCaretBase;
import consulo.codeEditor.impl.CodeEditorCaretModelBase;

/**
 * Headless caret. The whole caret protocol - offset, logical position, selection, word boundaries and
 * the document-update bookkeeping - is implemented by {@link CodeEditorCaretBase} against the document
 * and the editor models, with no rendering surface involved, so nothing has to be weakened here.
 *
 * @author VISTALL
 */
public class HeadlessCaret extends CodeEditorCaretBase {
    public HeadlessCaret(CodeEditorBase editor, CodeEditorCaretModelBase caretModel) {
        super(editor, caretModel);
    }
}
