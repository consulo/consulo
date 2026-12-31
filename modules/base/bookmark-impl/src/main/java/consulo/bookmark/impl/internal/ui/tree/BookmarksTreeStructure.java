// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.localize.LocalizeValue;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.CompoundTreeStructureProvider;
import consulo.project.ui.view.tree.TreeStructureProvider;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.PresentableNodeDescriptor;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.ex.util.TextAttributeUtil;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public class BookmarksTreeStructure implements TreeModel<AbstractTreeNode> {
    private final BookmarksView myView;
    private final RootNode myRoot;
    private final FolderNodeComparator myComparator;

    public BookmarksTreeStructure(BookmarksView view) {
        myView = view;
        myRoot = new RootNode(view);
        myComparator = new FolderNodeComparator(view.getProject());
    }

    @RequiredReadAction
    private Collection<AbstractTreeNode> getChildElements(AbstractTreeNode node) {
        if (myView.isPopup() && !(node instanceof RootNode) && !(node instanceof GroupNode)) {
            return List.of();
        }
        Collection<AbstractTreeNode> children = node.getChildren();
        FolderNode parent = children.isEmpty() ? null : BookmarkNode.parentFolderNode(node);
        TreeStructureProvider provider = parent == null ? null : CompoundTreeStructureProvider.get(myView.getProject());
        return provider == null ? children : provider.modify(node, children, parent.getSettings());
    }

    @Override
    @RequiredReadAction
    public void buildChildren(Function<AbstractTreeNode, TreeNode<AbstractTreeNode>> nodeFactory, @Nullable AbstractTreeNode parentValue) {
        AbstractTreeNode<?> parent = parentValue == null ? myRoot : parentValue;
        for (AbstractTreeNode<?> child : getChildElements(parent)) {
            if (child.getParent() == null) {
                child.setParent(parent);
            }
            child.update();
            TreeNode<AbstractTreeNode> node = nodeFactory.apply(child);
            node.setLeaf(child instanceof LineNode || getChildElements(child).isEmpty());
            node.setRenderer(BookmarksTreeStructure::render);
        }
    }

    @Override
    public Comparator<TreeNode<AbstractTreeNode>> getNodeComparator() {
        return (node1, node2) -> myComparator.compare(node1.getValue(), node2.getValue());
    }

    @Override
    @RequiredUIAccess
    public boolean onDoubleClick(Tree<AbstractTreeNode> tree, TreeNode<AbstractTreeNode> node) {
        return !myView.editSource(node.getValue());
    }

    private static void render(AbstractTreeNode<?> node, TextItemPresentation itemPresentation) {
        PresentationData presentation = node.getPresentation();
        itemPresentation.withIcon(presentation.getIcon());
        itemPresentation.withBackgroundColor(presentation.getBackground());
        if (presentation.getTooltip() != null) {
            itemPresentation.withTooltip(LocalizeValue.of(presentation.getTooltip()));
        }
        List<PresentableNodeDescriptor.ColoredFragment> fragments = presentation.getColoredText();
        if (fragments.isEmpty()) {
            itemPresentation.append(
                presentation.getPresentableText(),
                TextAttributeUtil.toTextAttribute(null, presentation.getForcedTextForeground())
            );
        }
        for (PresentableNodeDescriptor.ColoredFragment fragment : fragments) {
            itemPresentation.append(
                fragment.getText(),
                TextAttributeUtil.toTextAttribute(fragment.getAttributes(), presentation.getForcedTextForeground())
            );
        }
        String location = presentation.getLocationString();
        if (location != null && !location.isEmpty()) {
            itemPresentation.append(LocalizeValue.of(" " + location), TextAttribute.GRAYED);
        }
    }
}
