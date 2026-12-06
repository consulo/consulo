/*
 * Copyright 2000-2026 JetBrains s.r.o. and contributors.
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
package consulo.fileEditor.impl.internal;

import consulo.annotation.access.RequiredWriteAction;
import consulo.document.Document;

/**
 * The text a merge made of the unsaved changes of a document and the change of its file on disk.
 */
final class ResolvedConflict implements MergeAttempt {
    private final CharSequence myText;
    private final long myExpectedDocumentStamp;
    private boolean myApplied;

    ResolvedConflict(CharSequence text, long expectedDocumentStamp) {
        myText = text;
        myExpectedDocumentStamp = expectedDocumentStamp;
    }

    /**
     * Call before the reload. The reload gives the document the stamp of the file, so the answer is false after it.
     */
    boolean isUpToDate(Document document) {
        return myExpectedDocumentStamp == document.getModificationStamp();
    }

    @RequiredWriteAction
    void applyTo(Document document) {
        document.setText(myText);
        myApplied = true;
    }

    @Override
    public AutomergeResult result() {
        return myApplied ? AutomergeResult.MERGED : AutomergeResult.NOT_APPLIED;
    }
}
