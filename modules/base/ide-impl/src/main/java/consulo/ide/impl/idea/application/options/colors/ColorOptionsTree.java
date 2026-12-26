/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.ide.impl.idea.application.options.colors;

import consulo.colorScheme.ui.ColorAndFontDescription;
import consulo.colorScheme.ui.ColorSchemeUIConstants;
import consulo.colorScheme.ui.EditorSchemeAttributeDescriptor;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.ScrollableLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Options of one page as a tree. What is selected is held here and not asked from the tree, which loads its nodes later.
 *
 * @author Rustam Vishnyakov
 */
public class ColorOptionsTree {
    /**
     * A group, or an option when there is a descriptor. Kept when another scheme with the same options is shown.
     */
    private static final class Option {
        private final String myName;
        private final @Nullable String myType;
        private final List<Option> myChildren = new ArrayList<>();
        private @Nullable EditorSchemeAttributeDescriptor myDescriptor;

        private Option(String name, @Nullable EditorSchemeAttributeDescriptor descriptor) {
            myName = name;
            myDescriptor = descriptor;
            myType = descriptor == null ? null : descriptor.getType();
        }

        private String getSearchText() {
            return myDescriptor != null ? myDescriptor.toString() : myName;
        }

        private boolean isSameAs(Option option) {
            if (!myName.equals(option.myName)
                || !StringUtil.equals(myType, option.myType)
                || (myDescriptor == null) != (option.myDescriptor == null)
                || myChildren.size() != option.myChildren.size()) {
                return false;
            }

            for (int i = 0; i < myChildren.size(); i++) {
                if (!myChildren.get(i).isSameAs(option.myChildren.get(i))) {
                    return false;
                }
            }
            return true;
        }

        private void takeDescriptors(Option option) {
            myDescriptor = option.myDescriptor;
            for (int i = 0; i < myChildren.size(); i++) {
                myChildren.get(i).takeDescriptors(option.myChildren.get(i));
            }
        }

        private @Nullable Option find(Predicate<Option> condition) {
            for (Option child : myChildren) {
                if (condition.test(child)) {
                    return child;
                }

                Option inner = child.find(condition);
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
    }

    private class OptionModel implements TreeModel<Option> {
        @Override
        public void buildChildren(Function<Option, TreeNode<Option>> nodeFactory, @Nullable Option parentValue) {
            Option parent = parentValue == null ? myRoot : parentValue;
            for (Option option : parent.myChildren) {
                TreeNode<Option> node = nodeFactory.apply(option);
                node.setLeaf(option.myChildren.isEmpty());
                node.setRenderer((value, presentation) -> presentation.append(value.myName));
            }
        }
    }

    private static final Comparator<EditorSchemeAttributeDescriptor> ATTR_COMPARATOR =
        (o1, o2) -> StringUtil.naturalCompare(o1.toString(), o2.toString());

    private final LocalizeValue myCategoryName;
    private final Runnable myOnSelected;

    private Option myRoot = new Option("", null);
    private @Nullable Option mySelected;

    private final Tree<Option> myTree;
    private final Component myComponent;
    private CompletableFuture<?> myLoading = CompletableFuture.completedFuture(null);

    @RequiredUIAccess
    public ColorOptionsTree(LocalizeValue categoryName, @RequiredUIAccess Runnable onSelected) {
        myCategoryName = categoryName;
        myOnSelected = onSelected;

        myTree = Tree.create(new OptionModel());
        myTree.setSpeedSearchConverter(node -> {
            Option option = node.getValue();
            return option == null ? "" : option.myName;
        });
        myTree.addSelectListener(event -> {
            TreeNode<Option> node = event.getValue();
            Option option = node == null ? null : node.getValue();
            // an option of the previous list can still be reported while the tree is loading
            if (option != null && option != mySelected && isShown(option)) {
                mySelected = option;
                myOnSelected.run();
            }
        });
        myComponent = ScrollableLayout.create(myTree);
    }

    public Component getComponent() {
        return myComponent;
    }

    public Component getTree() {
        return myTree;
    }

    public void dispose() {
        Disposer.dispose(myTree.destroyHook());
    }

    private boolean isShown(Option option) {
        return myRoot.find(it -> it == option) != null;
    }

    /**
     * Shows the options of the selected scheme. The selection stays when the option is still there.
     */
    @RequiredUIAccess
    public void fillOptions(ColorAndFontOptions options) {
        Option root = new Option("", null);
        for (EditorSchemeAttributeDescriptor descriptor : getOrderedDescriptors(options)) {
            List<String> path = extractPath(descriptor);
            if (path != null && path.size() > 1) {
                Option group = root;
                for (String groupName : path.subList(0, path.size() - 1)) {
                    group = ensureGroup(group, groupName);
                }
                group.myChildren.add(new Option(path.get(path.size() - 1), descriptor));
            }
            else {
                root.myChildren.add(new Option(descriptor.toString(), descriptor));
            }
        }

        if (myRoot.isSameAs(root)) {
            myRoot.takeDescriptors(root);
            return;
        }

        Option selected = mySelected;
        String selectedType = selected == null ? null : selected.myType;
        myRoot = root;
        mySelected = selectedType == null ? null : root.find(it -> selectedType.equals(it.myType));
        myLoading = myTree.refreshAll();
        showSelectedInTree();
    }

    private static Option ensureGroup(Option parent, String name) {
        for (Option child : parent.myChildren) {
            if (name.equals(child.myName)) {
                return child;
            }
        }

        Option group = new Option(name, null);
        parent.myChildren.add(group);
        return group;
    }

    private List<EditorSchemeAttributeDescriptor> getOrderedDescriptors(ColorAndFontOptions options) {
        List<EditorSchemeAttributeDescriptor> list = new ArrayList<>();
        for (EditorSchemeAttributeDescriptor description : options.getCurrentDescriptions()) {
            if (myCategoryName.equals(description.getGroup())) {
                list.add(description);
            }
        }
        list.sort(ATTR_COMPARATOR);
        return list;
    }

    public boolean hasSelection() {
        return mySelected != null;
    }

    public @Nullable ColorAndFontDescription getSelectedDescriptor() {
        Option selected = mySelected;
        return selected != null && selected.myDescriptor instanceof ColorAndFontDescription description ? description : null;
    }

    @RequiredUIAccess
    public void selectOptionByType(String attributeType) {
        select(myRoot.find(option -> attributeType.equals(option.myType)));
    }

    @RequiredUIAccess
    public void selectOptionByName(String optionName) {
        if (optionName.isEmpty()) {
            return;
        }

        Option option = myRoot.find(it -> optionName.equalsIgnoreCase(it.myName) || optionName.equalsIgnoreCase(it.getSearchText()));
        if (option == null) {
            // callers from the code know the key and not the name
            option = myRoot.find(it -> optionName.equals(it.myType));
        }
        select(option != null ? option : myRoot.find(it -> StringUtil.containsIgnoreCase(it.getSearchText(), optionName)));
    }

    @RequiredUIAccess
    private void select(@Nullable Option option) {
        if (option == null) {
            return;
        }

        boolean changed = mySelected != option;
        mySelected = option;
        showSelectedInTree();
        if (changed) {
            myOnSelected.run();
        }
    }

    @RequiredUIAccess
    private void showSelectedInTree() {
        Option selected = mySelected;
        if (selected == null) {
            return;
        }

        UIAccess uiAccess = UIAccess.current();
        myLoading.whenCompleteAsync((ignored, error) -> {
            TreeNode<Option> rootNode = myTree.getRootNode();
            if (rootNode == null || mySelected != selected) {
                return;
            }

            rootNode.findChildDeep(option -> option == selected).whenCompleteAsync((node, findError) -> {
                if (node != null && mySelected == selected) {
                    myTree.select(node);
                }
            }, uiAccess);
        }, uiAccess);
    }

    private static @Nullable List<String> extractPath(EditorSchemeAttributeDescriptor descriptor) {
        if (descriptor instanceof ColorAndFontDescription) {
            return StringUtil.split(descriptor.toString(), ColorSchemeUIConstants.NAME_SEPARATOR);
        }
        return null;
    }
}
