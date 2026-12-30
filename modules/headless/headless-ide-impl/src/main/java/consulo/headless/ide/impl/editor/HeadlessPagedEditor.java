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

import consulo.codeEditor.EditorKind;
import consulo.codeEditor.internal.PagedEditor;
import consulo.codeEditor.internal.PagedEditorListener;
import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * Nothing is ever visible here, so there is no page to be told about either.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public class HeadlessPagedEditor extends HeadlessEditor implements PagedEditor {
    @RequiredUIAccess
    public HeadlessPagedEditor(Document document, Project project) {
        super(document, true, project, EditorKind.MAIN_EDITOR);
    }

    @Override
    public void setPagedEditorListener(PagedEditorListener listener) {
    }

    @Override
    @RequiredUIAccess
    public void setVisiblePage(int page, int pageCount) {
    }

    @Override
    @RequiredUIAccess
    public int getContentHeight() {
        return getScrollingModel().getVisibleArea().height;
    }
}
