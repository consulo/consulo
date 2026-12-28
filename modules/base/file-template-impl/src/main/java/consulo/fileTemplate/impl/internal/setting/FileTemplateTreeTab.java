/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.fileTemplate.impl.internal.setting;

import consulo.application.Application;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileTemplate.FileTemplateDescriptor;
import consulo.fileTemplate.FileTemplateGroupDescriptor;
import consulo.fileTemplate.FileTemplateGroupDescriptorFactory;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.project.Project;
import consulo.ui.TextItemPresentation;
import consulo.ui.Tree;
import consulo.ui.TreeModel;
import consulo.ui.TreeNode;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Templates which are grouped by the plugins they belong to.
 *
 * @author Alexey Kudravtsev
 */
final class FileTemplateTreeTab extends FileTemplateTab {
    private final class Model implements TreeModel<FileTemplateDescriptor> {
        @Override
        public void buildChildren(
            Function<FileTemplateDescriptor, TreeNode<FileTemplateDescriptor>> nodeFactory,
            @Nullable FileTemplateDescriptor parent
        ) {
            if (parent == null) {
                for (FileTemplateGroupDescriptor group : myGroups) {
                    addNode(nodeFactory, group);
                }
            }
            else if (parent instanceof FileTemplateGroupDescriptor group) {
                for (FileTemplateDescriptor child : group.getTemplates()) {
                    addNode(nodeFactory, child);
                }
            }
        }

        private void addNode(
            Function<FileTemplateDescriptor, TreeNode<FileTemplateDescriptor>> nodeFactory,
            FileTemplateDescriptor descriptor
        ) {
            TreeNode<FileTemplateDescriptor> node = nodeFactory.apply(descriptor);
            node.setLeaf(!(descriptor instanceof FileTemplateGroupDescriptor));
            node.setRenderer(FileTemplateTreeTab.this::renderNode);
        }
    }

    private final List<FileTemplateGroupDescriptor> myGroups;
    private final Tree<FileTemplateDescriptor> myTree;

    @RequiredUIAccess
    FileTemplateTreeTab(
        FileTemplateCategory category,
        Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        List<FileTemplateGroupDescriptor> groups,
        Disposable uiDisposable
    ) {
        super(category, project, editorBoxBuilderFactory);
        myGroups = groups;

        myTree = Tree.create(new Model());
        myTree.setSpeedSearchConverter(node -> {
            FileTemplateDescriptor descriptor = node.getValue();
            return descriptor == null ? "" : descriptor.getDisplayName();
        });
        myTree.addSelectListener(event -> selectionChanged());
        Disposer.register(uiDisposable, myTree.destroyHook());

        initComponent(myTree, uiDisposable);
    }

    static List<FileTemplateGroupDescriptor> collectGroups(Application application) {
        List<FileTemplateGroupDescriptor> groups = new ArrayList<>();
        application.getExtensionPoint(FileTemplateGroupDescriptorFactory.class).forEachExtensionSafe(factory -> {
            FileTemplateGroupDescriptor group = factory.getFileTemplatesDescriptor();
            if (group != null) {
                groups.add(group);
            }
        });
        groups.sort(Comparator.comparing(FileTemplateGroupDescriptor::getTitle));
        return groups;
    }

    private void renderNode(FileTemplateDescriptor descriptor, TextItemPresentation presentation) {
        presentation.withIcon(descriptor.getIcon());

        FileTemplateDraft draft = findDraft(descriptor);
        if (draft == null) {
            presentation.append(descriptor.getDisplayName());
        }
        else {
            render(presentation, descriptor.getDisplayName(), draft);
        }
    }

    private @Nullable FileTemplateDraft findDraft(@Nullable FileTemplateDescriptor descriptor) {
        FileTemplateDrafts drafts = getDrafts();
        if (drafts == null || descriptor == null || descriptor instanceof FileTemplateGroupDescriptor) {
            return null;
        }

        String name = descriptor.getFileName();
        for (FileTemplateDraft draft : drafts.get(getCategory())) {
            FileTemplateBase template = draft.getTemplate();
            if (name.equals(template.getQualifiedName()) || name.equals(template.getName())) {
                return draft;
            }
        }
        return null;
    }

    @RequiredUIAccess
    @Override
    protected void showTemplates() {
        TreeNode<FileTemplateDescriptor> root = myTree.getRootNode();
        if (root != null) {
            refreshLoaded(root);
        }
    }

    /**
     * Another scheme has the same templates, only their colors differ.
     */
    @RequiredUIAccess
    private void refreshLoaded(TreeNode<FileTemplateDescriptor> parent) {
        for (TreeNode<FileTemplateDescriptor> child : parent.getLoadedChildren()) {
            myTree.refreshItem(child);
            refreshLoaded(child);
        }
    }

    @Override
    protected @Nullable FileTemplateDraft getSelected() {
        TreeNode<FileTemplateDescriptor> node = myTree.getSelectedNode();
        return node == null ? null : findDraft(node.getValue());
    }

    @RequiredUIAccess
    @Override
    protected void select(FileTemplateDraft draft) {
        // nothing here can be added or renamed, so there is nothing to lead the user to
    }

    @RequiredUIAccess
    @Override
    protected void updateSelected() {
        TreeNode<FileTemplateDescriptor> node = myTree.getSelectedNode();
        if (node != null) {
            myTree.refreshItem(node);
        }
    }

    @RequiredUIAccess
    @Override
    protected void templateRemoved(int index) {
        // the templates of the plugins stay
    }
}
