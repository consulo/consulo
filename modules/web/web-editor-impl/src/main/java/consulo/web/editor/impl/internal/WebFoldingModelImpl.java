/*
 * Copyright 2013-2018 consulo.io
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
package consulo.web.editor.impl.internal;

import consulo.codeEditor.impl.CodeEditorBase;
import consulo.codeEditor.impl.CodeEditorFoldingModelBase;

/**
 * @author VISTALL
 * @since 2018-05-10
 */
public class WebFoldingModelImpl extends CodeEditorFoldingModelBase {
    public WebFoldingModelImpl(CodeEditorBase editor) {
        super(editor);
    }

    @Override
    protected void onCustomFoldRegionPropertiesChangeToEditor(
        boolean widthChanged,
        boolean heightChanged,
        boolean gutterMarkChanged,
        boolean repaintRequested
    ) {
        if (gutterMarkChanged) {
            ((WebEditorImpl) myEditor).scheduleGutterMarksUpdate();
        }
        // the size is the one the browser reported, so only a new content has to be pushed
        if (repaintRequested) {
            ((WebEditorImpl) myEditor).scheduleFoldRegionsUpdate();
        }
    }

    /**
     * The end of a batch is the only point where the regions are consistent - the folding pass creates,
     * removes and toggles them one by one inside it.
     */
    @Override
    protected void notifyBatchFoldingProcessingDoneToEditor() {
        ((WebEditorImpl)myEditor).scheduleFoldRegionsUpdate();
    }
}
