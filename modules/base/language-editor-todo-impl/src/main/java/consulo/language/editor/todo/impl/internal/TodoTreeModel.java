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
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.language.editor.todo.impl.internal.node.SummaryNode;
import consulo.language.editor.todo.impl.internal.node.TodoItemNode;
import consulo.localize.LocalizeValue;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.ex.util.TextAttributeUtil;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * @author VISTALL
 * @since 2026-12-31
 */
class TodoTreeModel implements TreeModel<AbstractTreeNode> {
    private final TodoTreeStructure myStructure;

    TodoTreeModel(TodoTreeStructure structure) {
        myStructure = structure;
    }

    @RequiredReadAction
    @Override
    public void buildChildren(Function<AbstractTreeNode, TreeNode<AbstractTreeNode>> nodeFactory, @Nullable AbstractTreeNode parentValue) {
        AbstractTreeNode parent = parentValue == null ? (AbstractTreeNode) myStructure.getRootElement() : parentValue;
        List<AbstractTreeNode> children;
        try {
            children = myStructure.getChildren(parent);
        }
        catch (IndexNotReadyException e) {
            // the tree is read again after the indexing
            return;
        }

        for (AbstractTreeNode child : children) {
            child.update();
            // an element which is not valid drops its value when it is updated
            if (child.getValue() == null) {
                continue;
            }
            TreeNode<AbstractTreeNode> node = nodeFactory.apply(child);
            // the other ones are there because of the items in them, and reading them is expensive
            node.setLeaf(child instanceof TodoItemNode || child instanceof SummaryNode summary && summary.isEmpty());
            node.setRenderer(TodoTreeModel::render);
        }
    }

    private static void render(AbstractTreeNode node, TextItemPresentation itemPresentation) {
        PresentationData presentation = node.getPresentation();
        if (presentation.getTooltip() != null) {
            itemPresentation.withTooltip(LocalizeValue.of(presentation.getTooltip()));
        }
        if (node instanceof SummaryNode) {
            itemPresentation.append(presentation.getPresentableText(), TextAttribute.REGULAR_BOLD);
            return;
        }

        itemPresentation.withIcon(presentation.getIcon());
        itemPresentation.withBackgroundColor(presentation.getBackground());
        if (node instanceof TodoItemNode itemNode) {
            for (Pair<String, TextAttribute> fragment : itemNode.getFragments()) {
                itemPresentation.append(fragment.getFirst(), fragment.getSecond());
            }
            return;
        }

        itemPresentation.append(
            presentation.getPresentableText(),
            TextAttributeUtil.toTextAttribute(null, presentation.getForcedTextForeground())
        );
        String location = presentation.getLocationString();
        if (location != null && !location.isEmpty()) {
            itemPresentation.append(" " + location, TextAttribute.GRAYED);
        }
    }
}
