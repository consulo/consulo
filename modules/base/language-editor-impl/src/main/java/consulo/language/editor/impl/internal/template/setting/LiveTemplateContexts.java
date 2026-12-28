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
package consulo.language.editor.impl.internal.template.setting;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.context.EverywhereContextType;
import consulo.language.editor.template.context.TemplateContext;
import consulo.language.editor.template.context.TemplateContextType;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBoxTree;
import consulo.ui.CheckBoxTreePolicy;
import consulo.ui.Component;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.layout.ScrollableLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The places a template can be expanded at.
 */
final class LiveTemplateContexts {
    private LiveTemplateContexts() {
    }

    static List<TemplateContextType> getEnabled(TemplateImpl template) {
        List<TemplateContextType> enabled = new ArrayList<>();
        template.createContext().forEach((type, value) -> {
            if (value) {
                enabled.add(type);
            }
        });
        return enabled;
    }

    /**
     * Changes the context alone. The ones below it which followed it so far keep their state.
     */
    static void setEnabled(TemplateImpl template, TemplateContextType type, boolean enabled) {
        TemplateContext context = template.getTemplateContext();
        Map<TemplateContextType, Boolean> before = template.createContext();
        if (context.isEnabled(type) == enabled) {
            return;
        }

        context.setEnabled(type, enabled);
        before.forEach((other, value) -> {
            if (other != type && context.isEnabled(other) != value) {
                context.setEnabled(other, value);
            }
        });
    }

    static boolean isExpandableFromEditor(TemplateImpl template) {
        List<TemplateContextType> enabled = getEnabled(template);
        return enabled.isEmpty() || enabled.stream().anyMatch(TemplateContextType::isExpandableFromEditor);
    }

    /**
     * @return for example {@code Java: statement, expression; XML}, empty when there is no context
     */
    static String describe(TemplateImpl template) {
        StringBuilder builder = new StringBuilder();
        String lastPrefix = "";
        for (TemplateContextType type : getEnabled(template)) {
            TemplateContextType base = type.getBaseContextType();
            String name = getName(type).get();
            String prefix = "";
            if (base != null && !(base instanceof EverywhereContextType)) {
                prefix = getName(base).get() + ": ";
                name = StringUtil.decapitalize(name);
            }
            if (type instanceof EverywhereContextType) {
                name = CodeInsightLocalize.dialogEditTemplateContextOther().get();
            }
            if (!builder.isEmpty()) {
                builder.append(lastPrefix.equals(prefix) ? ", " : "; ");
            }
            if (!lastPrefix.equals(prefix)) {
                builder.append(prefix);
                lastPrefix = prefix;
            }
            builder.append(name);
        }
        return builder.toString();
    }

    private static LocalizeValue getName(TemplateContextType type) {
        return type.getPresentableName().map(Presentation.NO_MNEMONIC);
    }

    /**
     * A context with others below it is a group. What it stands for itself is the last item of the group.
     */
    static final class Descriptor extends DialogDescriptor {
        private static final class Item {
            private final TemplateContextType myType;
            private final List<Item> myChildren = new ArrayList<>();
            private boolean myOther;

            private Item(TemplateContextType type) {
                myType = type;
            }

            private boolean isGroup() {
                return !myChildren.isEmpty();
            }
        }

        private static final class Model implements TreeModel<Item> {
            private final List<Item> myRoots;

            private Model(List<Item> roots) {
                myRoots = roots;
            }

            @Override
            public void buildChildren(Function<Item, TreeNode<Item>> nodeFactory, @Nullable Item parent) {
                for (Item item : parent == null ? myRoots : parent.myChildren) {
                    TreeNode<Item> node = nodeFactory.apply(item);
                    node.setLeaf(!item.isGroup());
                    node.setRenderer((value, presentation) -> presentation.append(
                        value.myOther ? CodeInsightLocalize.dialogEditTemplateContextOther() : getName(value.myType)
                    ));
                }
            }

            @Override
            public boolean isNeedBuildChildrenBeforeOpen(TreeNode<Item> node) {
                return true;
            }
        }

        private static final CheckBoxTreePolicy CHECK_POLICY = new CheckBoxTreePolicy(true, true, false, true);

        private final List<Item> myRoots = new ArrayList<>();
        private final Map<TemplateContextType, Boolean> myStates;

        Descriptor(TemplateImpl template) {
            super(CodeInsightLocalize.dialogEditTemplateContextDialogTitle());
            myStates = template.createContext();

            Map<TemplateContextType, Item> items = new LinkedHashMap<>();
            myStates.keySet().forEach(type -> items.put(type, new Item(type)));
            items.forEach((type, item) -> {
                Item parent = items.get(type.getBaseContextType());
                (parent == null ? myRoots : parent.myChildren).add(item);
            });
            items.values().forEach(item -> {
                if (item.isGroup()) {
                    Item other = new Item(item.myType);
                    other.myOther = true;
                    item.myChildren.add(other);
                }
            });
        }

        @Override
        public WidthAndHeight getInitialSize() {
            return WidthAndHeight.ofFont(30, 40);
        }

        @RequiredUIAccess
        @Override
        public Component createCenterComponent(Disposable uiDisposable) {
            CheckBoxTree<Item> tree = CheckBoxTree.create(new Model(myRoots));
            tree.setSpeedSearchConverter(node -> node.getValue() instanceof Item item ? getName(item.myType).get() : "");
            Disposer.register(uiDisposable, tree.destroyHook());

            tree.setCheckPolicy(CheckBoxTreePolicy.INDEPENDENT);
            myRoots.forEach(item -> check(tree, item));
            tree.setCheckPolicy(CHECK_POLICY);
            tree.addCheckListener(event -> {
                if (!event.getValue().isGroup()) {
                    myStates.put(event.getValue().myType, event.isChecked());
                }
            });

            expandChecked(tree);
            return ScrollableLayout.create(tree);
        }

        @RequiredUIAccess
        private boolean check(CheckBoxTree<Item> tree, Item item) {
            boolean checked = !item.isGroup() && myStates.get(item.myType);
            if (item.isGroup()) {
                checked = true;
                for (Item child : item.myChildren) {
                    checked &= check(tree, child);
                }
            }
            tree.setChecked(item, checked);
            return checked;
        }

        private boolean hasChecked(Item item) {
            return item.isGroup() ? item.myChildren.stream().anyMatch(this::hasChecked) : myStates.get(item.myType);
        }

        @RequiredUIAccess
        private void expandChecked(CheckBoxTree<Item> tree) {
            UIAccess uiAccess = UIAccess.current();
            tree.refreshAll().whenCompleteAsync((ignored, error) -> {
                TreeNode<Item> root = tree.getRootNode();
                if (root != null) {
                    // there is nothing to see until the roots are open
                    myRoots.forEach(item -> expand(tree, root, item, uiAccess));
                }
            }, uiAccess);
        }

        /**
         * Opens the item, and those below it which lead to something checked.
         */
        @RequiredUIAccess
        private void expand(CheckBoxTree<Item> tree, TreeNode<Item> parent, Item item, UIAccess uiAccess) {
            if (!item.isGroup()) {
                return;
            }

            parent.findChild(value -> value == item).thenAcceptAsync(node -> {
                if (node != null) {
                    tree.expand(node).whenCompleteAsync((ignored, error) -> {
                        for (Item child : item.myChildren) {
                            if (hasChecked(child)) {
                                expand(tree, node, child, uiAccess);
                            }
                        }
                    }, uiAccess);
                }
            }, uiAccess);
        }

        void applyTo(TemplateImpl template) {
            myStates.forEach((type, enabled) -> setEnabled(template, type, enabled));
        }
    }
}
