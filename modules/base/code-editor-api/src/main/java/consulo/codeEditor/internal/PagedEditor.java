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

import consulo.codeEditor.RealEditor;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * An editor of a text which is too long to be loaded at once. The document holds only the pages around the visible one,
 * and the owner of the editor puts them there and takes them out.
 * <p>
 * The editor scrolls over its document as any other one does - by the wheel, the keys, the caret. The scroll bar it shows
 * is of the whole text, with one step for each page.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public interface PagedEditor extends RealEditor {
    void setPagedEditorListener(PagedEditorListener listener);

    /**
     * Moves the scroll bar without telling the listener.
     *
     * @param page      the page which is visible, from {@code 0} to {@code pageCount}
     * @param pageCount how many pages the whole text has
     */
    @RequiredUIAccess
    void setVisiblePage(int page, int pageCount);

    /**
     * The height of the document, or the one of the view when the document is shorter.
     */
    @RequiredUIAccess
    int getContentHeight();
}
