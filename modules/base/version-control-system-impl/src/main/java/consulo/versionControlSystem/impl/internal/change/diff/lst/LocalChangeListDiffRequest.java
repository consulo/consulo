// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.diff.lst;

import consulo.diff.content.DiffContent;
import consulo.diff.content.DocumentContent;
import consulo.diff.internal.AssignmentTracker;
import consulo.diff.request.ContentDiffRequest;
import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.impl.internal.LineStatusTrackerManager;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerI;
import consulo.versionControlSystem.lineStatus.LineStatusTrackerManagerI;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

public class LocalChangeListDiffRequest extends ContentDiffRequest {
    private final Project myProject;
    private final VirtualFile myVirtualFile;
    private final Document myDocument;
    private final String myChangelistId;
    private final String myChangelistName;
    private final ContentDiffRequest myRequest;

    private final AssignmentTracker myAssignmentTracker = new LstAssignmentTracker();

    /**
     * @param document the document of the {@code virtualFile}, which the local content of the {@code request} shows
     */
    public LocalChangeListDiffRequest(
        Project project,
        VirtualFile virtualFile,
        Document document,
        String changelistId,
        String changelistName,
        ContentDiffRequest request
    ) {
        myProject = project;
        myVirtualFile = virtualFile;
        myDocument = document;
        myChangelistId = changelistId;
        myChangelistName = changelistName;
        myRequest = request;
    }

    public Project getProject() {
        return myProject;
    }

    public VirtualFile getVirtualFile() {
        return myVirtualFile;
    }

    public Document getDocument() {
        return myDocument;
    }

    public String getChangelistId() {
        return myChangelistId;
    }

    public String getChangelistName() {
        return myChangelistName;
    }

    public ContentDiffRequest getRequest() {
        return myRequest;
    }

    public @Nullable LineStatusTrackerI getLineStatusTracker() {
        return LineStatusTrackerManagerI.getInstance(myProject).getLineStatusTracker(myDocument);
    }

    @Override
    public @Nullable String getTitle() {
        return VcsLocalize.changeDialogTitleChangeListName(String.valueOf(myRequest.getTitle()), myChangelistName).get();
    }

    @Override
    public List<DiffContent> getContents() {
        return myRequest.getContents();
    }

    @Override
    public List<String> getContentTitles() {
        List<String> titles = myRequest.getContentTitles();
        String title1 = titles.get(0);
        String title2 = titles.get(1);
        String ourTitle2 = title2 != null ? VcsLocalize.changeDialogTitleInChangeListName(title2, myChangelistName).get() : null;
        return Arrays.asList(title1, ourTitle2);
    }

    @Override
    public <T> @Nullable T getUserData(Key<T> key) {
        return myRequest.getUserData(key);
    }

    @Override
    public <T> void putUserData(Key<T> key, @Nullable T value) {
        myRequest.putUserData(key, value);
    }

    @Override
    @RequiredUIAccess
    public void onAssigned(boolean isAssigned) {
        myRequest.onAssigned(isAssigned);
        myAssignmentTracker.onAssigned(isAssigned);
    }

    @RequiredUIAccess
    private void installTracker() {
        LineStatusTrackerManagerI.getInstance(myProject).requestTrackerFor(myDocument, this);

        DocumentContent beforeContent = (DocumentContent) getContents().get(0);
        CharSequence beforeText = beforeContent.getDocument().getImmutableCharSequence();
        LineStatusTrackerManager.getInstanceImpl(myProject).offerTrackerContent(myDocument, beforeText);
    }

    @RequiredUIAccess
    private void releaseTracker() {
        LineStatusTrackerManagerI.getInstance(myProject).releaseTrackerFor(myDocument, this);
    }

    private class LstAssignmentTracker extends AssignmentTracker {
        private boolean myInstalled;

        @Override
        @RequiredUIAccess
        public void onEachAssignment() {
            if (!myInstalled) {
                installTracker();
                myInstalled = true;
            }
        }

        @Override
        @RequiredUIAccess
        public void onLastUnassignment() {
            if (myInstalled) {
                releaseTracker();
                myInstalled = false;
            }
        }
    }
}
