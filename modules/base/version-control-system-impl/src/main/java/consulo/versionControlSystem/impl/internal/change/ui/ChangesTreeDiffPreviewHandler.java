// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.application.util.ListSelection;
import consulo.diff.chain.DiffRequestProducer;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor.Wrapper;

import java.util.ArrayList;
import java.util.List;

public abstract class ChangesTreeDiffPreviewHandler {
    public boolean isShowAllChangesForEmptySelection() {
        return true;
    }

    public abstract Iterable<Wrapper> iterateSelectedChanges(UnifiedChangesTree tree);

    public abstract Iterable<Wrapper> iterateAllChanges(UnifiedChangesTree tree);

    public Iterable<Wrapper> iterateChangesFromSameGroup(UnifiedChangesTree tree, Wrapper change) {
        return iterateAllChanges(tree);
    }

    @RequiredUIAccess
    public abstract void selectChange(UnifiedChangesTree tree, Wrapper change);

    public boolean hasContent(UnifiedChangesTree tree) {
        Iterable<Wrapper> producers = isShowAllChangesForEmptySelection() ? iterateAllChanges(tree) : iterateSelectedChanges(tree);
        return producers.iterator().hasNext();
    }

    public ListSelection<? extends DiffRequestProducer> collectDiffProducers(UnifiedChangesTree tree, boolean selectedOnly) {
        Project project = tree.getProject();
        Iterable<Wrapper> producers = selectedOnly ? iterateSelectedChanges(tree) : iterateAllChanges(tree);
        List<Wrapper> list = new ArrayList<>();
        producers.forEach(list::add);
        return ListSelection.create(list, null)
            .withExplicitSelection(selectedOnly)
            .map(it -> it.createProducer(project));
    }
}
