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
package consulo.execution.coverage.impl.internal.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.view.CoverageViewExtension;
import consulo.language.psi.PsiElement;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.virtualFileSystem.VirtualFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Leaves out the elements the filters of the coverage view reject, and the directories and packages nothing is left of. Keeps what
 * it has read, so another one is needed when the coverage, the filters or the modified files have changed.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public class CoverageNodeFilter {
    private final CoverageViewExtension myExtension;
    private final CoverageViewManager.StateBean myStateBean;
    private final Predicate<VirtualFile> myModifiedFiles;
    // a parent is shown by what is below it, so every level would read all the levels below again
    private final Map<AbstractTreeNode, List<AbstractTreeNode>> myChildren = new ConcurrentHashMap<>();

    public CoverageNodeFilter(
        CoverageViewExtension extension,
        CoverageViewManager.StateBean stateBean,
        Predicate<VirtualFile> modifiedFiles
    ) {
        myExtension = extension;
        myStateBean = stateBean;
        myModifiedFiles = modifiedFiles;
    }

    @RequiredReadAction
    public List<AbstractTreeNode> getChildren(AbstractTreeNode<?> node) {
        if (!myStateBean.myHideFullyCovered && !myStateBean.myShowOnlyModified) {
            return List.copyOf(node.getChildren());
        }

        List<AbstractTreeNode> known = myChildren.get(node);
        if (known != null) {
            return known;
        }
        List<AbstractTreeNode> children = new ArrayList<>();
        for (AbstractTreeNode<?> child : node.getChildren()) {
            if (isAccepted(child)) {
                children.add(child);
            }
        }
        myChildren.put(node, children);
        return children;
    }

    @RequiredReadAction
    private boolean isAccepted(AbstractTreeNode<?> node) {
        if (!(node.getValue() instanceof PsiElement element) || element.getContainingFile() == null) {
            // a directory or a package
            return !getChildren(node).isEmpty();
        }
        if (myStateBean.myShowOnlyModified) {
            VirtualFile file = myExtension.getVirtualFile(element);
            if (file == null || !myModifiedFiles.test(file)) {
                return false;
            }
        }
        return !myStateBean.myHideFullyCovered || !myExtension.isFullyCovered(node) || !getChildren(node).isEmpty();
    }
}
