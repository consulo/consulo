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
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.localize.LocalizeValue;
import consulo.ui.TextAttribute;
import consulo.ui.TextEffect;
import consulo.ui.TextItemPresentation;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.ui.style.StandardColors;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Shows the nodes which are built already. What a row shows is read here, in background, and not when the row is drawn.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class InspectionTreeModel implements TreeModel<InspectionTreeNode> {
    private static final int MAX_LEVEL_TYPES = 5;

    private record Fragment(LocalizeValue text, TextAttribute attribute) {
    }

    private record RowPresentation(String text, TextAttribute attribute, @Nullable Image icon, List<Fragment> tail) {
        private void render(TextItemPresentation presentation) {
            presentation.withIcon(icon);
            presentation.append(text, attribute);
            for (Fragment fragment : tail) {
                presentation.append(fragment.text(), fragment.attribute());
            }
        }
    }

    private final GlobalInspectionContextImpl myContext;
    private volatile @Nullable InspectionTreeNode myRoot;

    InspectionTreeModel(GlobalInspectionContextImpl context) {
        myContext = context;
    }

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
    private RowPresentation createPresentation(InspectionTreeNode node) {
        TextAttribute attribute = node.appearsBold() ? TextAttribute.REGULAR_BOLD : getMainAttribute(node);
        if (node.isResolved()) {
            attribute = attribute.withEffect(TextEffect.STRIKEOUT);
        }
        else if (!node.isValid()) {
            attribute = TextAttribute.GRAYED;
        }
        return new RowPresentation(node.toString(), attribute, node.getIcon(), node.isLeaf() ? List.of() : createTail(node));
    }

    @RequiredReadAction
    private List<Fragment> createTail(InspectionTreeNode node) {
        List<Fragment> tail = new ArrayList<>();
        if (node instanceof InspectionRootNode) {
            String profile = myContext.getCurrentProfile().getDisplayName();
            if (!StringUtil.isEmpty(profile)) {
                addTail(tail, InspectionLocalize.inspectionResultsProfile(profile), TextAttribute.GRAYED);
            }
        }

        Map<HighlightDisplayLevel, Integer> levels = node.getProblemLevels();
        if (levels.size() > MAX_LEVEL_TYPES) {
            int sum = levels.values().stream().mapToInt(Integer::intValue).sum();
            addTail(tail, InspectionLocalize.inspectionProblemDescriptorCount(sum), TextAttribute.GRAYED);
        }
        else {
            levels.forEach((level, count) -> addTail(
                tail,
                getCountMessage(level.getSeverity(), count),
                level == HighlightDisplayLevel.ERROR && !myContext.getUIOptions().GROUP_BY_SEVERITY
                    ? TextAttribute.ERROR
                    : TextAttribute.GRAYED
            ));
        }
        return tail;
    }

    private static void addTail(List<Fragment> tail, LocalizeValue text, TextAttribute attribute) {
        tail.add(new Fragment(LocalizeValue.join(LocalizeValue.space(), LocalizeValue.space(), text), attribute));
    }

    private static LocalizeValue getCountMessage(HighlightSeverity severity, int count) {
        return switch (severity.myName) {
            case "ERROR" -> InspectionLocalize.errorSeverityCountMessage(count);
            case "WARNING" -> InspectionLocalize.warningSeverityCountMessage(count);
            case "WEAK WARNING" -> InspectionLocalize.weakWarningSeverityCountMessage(count);
            case "INFO" -> InspectionLocalize.infoSeverityCountMessage(count);
            case "INFORMATION" -> InspectionLocalize.informationSeverityCountMessage(count);
            case "SERVER PROBLEM" -> InspectionLocalize.serverProblemSeverityCountMessage(count);
            case "TYPO" -> InspectionLocalize.typoSeverityCountMessage(count);
            default -> InspectionLocalize.customSeverityCountMessage(count, severity.myName.toLowerCase(Locale.ROOT));
        };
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
