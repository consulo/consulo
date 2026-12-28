/*
 * Copyright 2013-2016 consulo.io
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
package consulo.language.editor.impl.internal.postfixTemplate;

import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.impl.internal.intention.setting.IntentionDescriptionPanel;
import consulo.language.editor.internal.postfixTemplate.PostfixTemplateMetaData;
import consulo.language.editor.postfixTemplate.PostfixTemplate;
import consulo.language.editor.postfixTemplate.PostfixTemplateProvider;
import consulo.language.editor.postfixTemplate.PostfixTemplatesSettings;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBoxTree;
import consulo.ui.Component;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author VISTALL
 * @since 2014-08-16
 */
public class PostfixTemplatesChildConfigurable implements Configurable, Configurable.NoScroll, Configurable.NoMargin {
    private static final int LIST_PROPORTION = 40;

    private final PostfixTemplateProvider myProvider;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    private List<PostfixTemplate> myTemplates = List.of();
    private @Nullable CheckBoxTree<PostfixTemplate> myTree;

    public PostfixTemplatesChildConfigurable(PostfixTemplateProvider provider, EditorBoxBuilderFactory editorBoxBuilderFactory) {
        myProvider = provider;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
    }

    public PostfixTemplateProvider getPostfixTemplateProvider() {
        return myProvider;
    }

    /**
     * @see PostfixTemplatesConfigurable#getId()
     */
    @Override
    public String getId() {
        return "editing.postfixCompletion." + myProvider.getLanguage().getID();
    }

    @Override
    public LocalizeValue getDisplayName() {
        return myProvider.getLanguage().getDisplayName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable uiDisposable) {
        List<PostfixTemplate> templates = new ArrayList<>(myProvider.getTemplates());
        templates.sort((o1, o2) -> StringUtil.naturalCompare(o1.getPresentableName(), o2.getPresentableName()));
        myTemplates = List.copyOf(templates);

        CheckBoxTree<PostfixTemplate> tree = CheckBoxTree.create(createModel());
        Disposer.register(uiDisposable, tree.destroyHook());
        myTree = tree;

        IntentionDescriptionPanel description = new IntentionDescriptionPanel(myEditorBoxBuilderFactory);
        tree.addSelectListener(event -> {
            TreeNode<PostfixTemplate> node = event.getValue();
            PostfixTemplate template = node == null ? null : node.getValue();
            if (template != null) {
                PluginDescriptor plugin = PluginManager.getPlugin(template.getClass());
                description.showPostfixTemplate(
                    PostfixTemplateMetaData.createMetaData(template),
                    plugin == null ? null : plugin.getPluginId()
                );
            }
        });

        reset();
        if (!myTemplates.isEmpty()) {
            focusTemplate(myTemplates.getFirst());
        }

        TwoComponentSplitLayout layout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
        layout.setFirstComponent(ScrollableLayout.create(tree));
        layout.setSecondComponent(description.getComponent());
        layout.setProportion(LIST_PROPORTION);
        return layout;
    }

    private TreeModel<PostfixTemplate> createModel() {
        return (nodeFactory, parentValue) -> {
            if (parentValue != null) {
                return;
            }

            for (PostfixTemplate template : myTemplates) {
                TreeNode<PostfixTemplate> node = nodeFactory.apply(template);
                node.setLeaf(true);
                node.setRenderer((value, presentation) -> presentation.append(template.getPresentableName()));
            }
        };
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        CheckBoxTree<PostfixTemplate> tree = myTree;
        if (tree == null) {
            return false;
        }

        PostfixTemplatesSettings settings = PostfixTemplatesSettings.getInstance();
        for (PostfixTemplate template : myTemplates) {
            if (tree.isChecked(template) != settings.isTemplateEnabled(template, myProvider)) {
                return true;
            }
        }
        return false;
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        CheckBoxTree<PostfixTemplate> tree = myTree;
        if (tree == null) {
            return;
        }

        PostfixTemplatesSettings settings = PostfixTemplatesSettings.getInstance();
        for (PostfixTemplate template : myTemplates) {
            if (tree.isChecked(template)) {
                settings.enableTemplate(template, myProvider);
            }
            else {
                settings.disableTemplate(template, myProvider);
            }
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        CheckBoxTree<PostfixTemplate> tree = myTree;
        if (tree == null) {
            return;
        }

        PostfixTemplatesSettings settings = PostfixTemplatesSettings.getInstance();
        for (PostfixTemplate template : myTemplates) {
            tree.setChecked(template, settings.isTemplateEnabled(template, myProvider));
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myTree = null;
        myTemplates = List.of();
    }

    @RequiredUIAccess
    public void focusTemplate(PostfixTemplate template) {
        CheckBoxTree<PostfixTemplate> tree = myTree;
        TreeNode<PostfixTemplate> root = tree == null ? null : tree.getRootNode();
        if (root == null) {
            return;
        }

        root.findChild(template::equals).whenCompleteAsync((node, error) -> {
            if (node != null && myTree == tree) {
                tree.select(node);
            }
        }, UIAccess.current());
    }
}
