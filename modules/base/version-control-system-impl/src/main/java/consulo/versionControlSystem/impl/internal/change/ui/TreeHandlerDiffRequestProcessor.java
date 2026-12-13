// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.impl.internal.change.ChangeViewDiffRequestProcessor;

public class TreeHandlerDiffRequestProcessor extends ChangeViewDiffRequestProcessor {
    protected final UnifiedChangesTree myTree;
    protected final ChangesTreeDiffPreviewHandler myHandler;

    @RequiredUIAccess
    public TreeHandlerDiffRequestProcessor(String place, UnifiedChangesTree tree, ChangesTreeDiffPreviewHandler handler) {
        super(tree.getProject(), place);
        myTree = tree;
        myHandler = handler;
    }

    @Override
    protected final Iterable<Wrapper> iterateSelectedChanges() {
        return myHandler.iterateSelectedChanges(myTree);
    }

    @Override
    public final Iterable<Wrapper> iterateAllChanges() {
        return myHandler.iterateAllChanges(myTree);
    }

    @Override
    protected final Iterable<Wrapper> iterateChangesInSameGroup(Wrapper change) {
        return myHandler.iterateChangesFromSameGroup(myTree, change);
    }

    @Override
    @RequiredUIAccess
    protected final void selectChange(Wrapper change) {
        myHandler.selectChange(myTree, change);
    }

    @Override
    protected boolean showAllChangesForEmptySelection() {
        return myHandler.isShowAllChangesForEmptySelection();
    }
}
