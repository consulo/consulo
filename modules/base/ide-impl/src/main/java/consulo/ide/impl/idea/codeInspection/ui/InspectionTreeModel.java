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
package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.localize.LocalizeValue;
import consulo.ui.TextAttribute;
import consulo.ui.TextEffect;
import consulo.ui.TextItemPresentation;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.style.StandardColors;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * Shows the nodes which are built already. What a row shows is read here, in background, and not when the row is drawn.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class InspectionTreeModel implements TreeModel<InspectionTreeNode> {
    /**
     * @param problemCount not positive for a node without children
     */
    private record RowPresentation(String text, TextAttribute attribute, @Nullable Image icon, int problemCount, boolean valid, boolean resolved) {
        private void render(TextItemPresentation presentation) {
            if (valid) {
                presentation.withIcon(icon);
            }
            presentation.append(text, patchAttribute(attribute));
            if (problemCount > 0) {
                append(presentation, InspectionLocalize.inspectionProblemDescriptorCount(problemCount), TextAttribute.GRAYED);
            }
            if (!valid) {
                append(presentation, InspectionLocalize.inspectionInvalidNodeText(), TextAttribute.ERROR);
            }
        }

        private void append(TextItemPresentation presentation, LocalizeValue value, TextAttribute textAttribute) {
            presentation.append(LocalizeValue.join(LocalizeValue.space(), value), patchAttribute(textAttribute));
        }

        private TextAttribute patchAttribute(TextAttribute textAttribute) {
            return resolved ? textAttribute.withEffect(TextEffect.STRIKEOUT) : textAttribute;
        }
    }

    private volatile @Nullable InspectionTreeNode myRoot;

    void setRoot(InspectionTreeNode root) {
        myRoot = root;
    }

    @Nullable InspectionTreeNode getRoot() {
        return myRoot;
    }

    @RequiredReadAction
    @Override
    public void buildChildren(
        Function<InspectionTreeNode, TreeNode<InspectionTreeNode>> nodeFactory,
        @Nullable InspectionTreeNode parentValue
    ) {
        InspectionTreeNode root = myRoot;
        List<InspectionTreeNode> children = parentValue != null ? parentValue.getChildren() : root == null ? List.of() : List.of(root);
        for (InspectionTreeNode child : children) {
            RowPresentation presentation = createPresentation(child);
            TreeNode<InspectionTreeNode> node = nodeFactory.apply(child);
            node.setLeaf(child.isLeaf());
            node.setRenderer((value, itemPresentation) -> presentation.render(itemPresentation));
        }
    }

    @RequiredReadAction
    private static RowPresentation createPresentation(InspectionTreeNode node) {
        return new RowPresentation(
            node.toString(),
            node.appearsBold() ? TextAttribute.REGULAR_BOLD : getMainAttribute(node),
            node.getIcon(),
            node.isLeaf() ? 0 : node.getProblemCount(),
            node.isValid(),
            node.isResolved()
        );
    }

    private static TextAttribute getMainAttribute(InspectionTreeNode node) {
        FileStatus status = node.getNodeStatus();
        ColorValue foreground = null;
        if (status != FileStatus.NOT_CHANGED) {
            foreground = status.getColor();
        }
        else if (node instanceof RefElementNode elementNode && elementNode.getElement() instanceof RefElement element) {
            RefElement containingEntry = element.getContainingEntry();
            if (containingEntry.isEntry() && containingEntry.isPermanentEntry()) {
                foreground = StandardColors.BLUE;
            }
        }
        return foreground == null ? TextAttribute.REGULAR : new TextAttribute(TextAttribute.STYLE_PLAIN, foreground);
    }
}
