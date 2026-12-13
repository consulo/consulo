/*
 * Copyright 2000-2010 JetBrains s.r.o.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.versionControlSystem.lineStatus;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * @author irengrig
 */
@ServiceAPI(value = ComponentScope.PROJECT, lazy = false)
public interface LineStatusTrackerManagerI {
    static LineStatusTrackerManagerI getInstance(Project project) {
        return project.getInstance(LineStatusTrackerManagerI.class);
    }

    /**
     * @see PartialLocalLineStatusTracker
     */
    @Nullable LineStatusTrackerI getLineStatusTracker(Document document);

    @Nullable LineStatusTrackerI getLineStatusTracker(VirtualFile file);

    /**
     * Convenience overload: resolves the document from the editor and delegates
     * to {@link #getLineStatusTracker(Document)}.
     */
    default @Nullable LineStatusTrackerI getLineStatusTracker(Editor editor) {
        return getLineStatusTracker(editor.getDocument());
    }

    /**
     * By default, trackers are created only for files with an opened {@link Editor}.
     * This method can be used to explicitly request a tracker to be created.
     * <p>
     * Callers MUST call {@link #releaseTrackerFor} when the tracker is no longer needed.
     * <p>
     * The tracker exists when the method returns, if the file can have one.
     * The tracker becomes {@link LineStatusTrackerI#isOperational() operational} later.
     *
     * @param requester Marker-object to blame those who did not call {@link #releaseTrackerFor}.
     */
    @RequiredUIAccess
    void requestTrackerFor(Document document, Object requester);

    @RequiredUIAccess
    void releaseTrackerFor(Document document, Object requester);


    /**
     * Whether {@link PartialLocalLineStatusTracker} can be created.
     */
    boolean arePartialChangelistsEnabled();

    boolean arePartialChangelistsEnabled(VirtualFile virtualFile);

    /**
     * Invoke callback on UI thread when none of the trackers has pending updates scheduled
     * ({@link LineStatusTrackerI#isOperational()} is up-to-date).
     */
    void invokeAfterUpdate(Runnable task);
}
