// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.application.util.ListSelection;
import consulo.diff.DiffEditorViewer;
import consulo.diff.chain.DiffRequestProducer;
import consulo.diff.impl.internal.editor.EditorTabDiffPreview;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.versionControlSystem.impl.internal.change.ui.UnifiedChangesTree;
import consulo.versionControlSystem.localize.VcsLocalize;
import org.jspecify.annotations.Nullable;

public class ChangesViewEditorDiffPreview extends EditorTabDiffPreview {
    private final UnifiedChangesTree myChangesView;
    private final boolean myAllowExcludeFromCommit;

    public ChangesViewEditorDiffPreview(UnifiedChangesTree changesView, boolean allowExcludeFromCommit) {
        super(changesView.getProject());
        myChangesView = changesView;
        myAllowExcludeFromCommit = allowExcludeFromCommit;
    }

    @Override
    public boolean hasContent() {
        return hasContentToDiff();
    }

    private boolean hasContentToDiff() {
        return ChangesViewDiffPreviewHandler.INSTANCE.iterateSelectedChanges(myChangesView).iterator().hasNext();
    }

    @Override
    @RequiredUIAccess
    protected DiffEditorViewer createViewer() {
        return createDiffPreviewProcessor(true);
    }

    @RequiredUIAccess
    private ChangesViewDiffPreviewProcessor createDiffPreviewProcessor(boolean isInEditor) {
        ChangesViewDiffPreviewProcessor processor = new ChangesViewDiffPreviewProcessor(myChangesView, isInEditor);
        processor.setAllowExcludeFromCommit(myAllowExcludeFromCommit);
        return processor;
    }

    @Override
    protected @Nullable ListSelection<? extends DiffRequestProducer> collectDiffProducers(boolean selectedOnly) {
        return ChangesViewDiffPreviewHandler.INSTANCE.collectDiffProducers(myChangesView, selectedOnly);
    }

    @Override
    public void updateDiffAction(AnActionEvent event) {
        event.getPresentation().setEnabled(hasContentToDiff());
    }

    @Override
    protected @Nullable String getEditorTabName(@Nullable DiffEditorViewer processor) {
        String fileName = processor instanceof UpdatableMultipleChangesDiffRequestProcessor changesProcessor
            ? changesProcessor.getCurrentChangeName()
            : null;
        return fileName != null
            ? VcsLocalize.commitEditorDiffPreviewTitle(fileName).get()
            : VcsLocalize.commitEditorDiffPreviewEmptyTitle().get();
    }
}
