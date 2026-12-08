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
package consulo.language.editor.impl.internal.structureView;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.dumb.IndexNotReadyException;
import consulo.component.util.ModificationTracker;
import consulo.disposer.Disposable;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorManager;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.tree.Group;
import consulo.fileEditor.structureView.tree.TreeElement;
import consulo.fileEditor.structureView.tree.TreeModel;
import consulo.language.editor.structureView.CustomRegionTreeElement;
import consulo.language.editor.structureView.PsiTreeElementBase;
import consulo.language.editor.structureView.StructureViewFactoryEx;
import consulo.language.psi.*;
import consulo.language.psi.event.PsiTreeChangeAdapter;
import consulo.language.psi.event.PsiTreeChangeEvent;
import consulo.language.psi.event.UiThreadPsiTreeChangeListener;
import consulo.navigation.LocationPresentation;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.smartTree.GroupWrapper;
import consulo.project.ui.view.tree.smartTree.TreeElementWrapper;
import consulo.ui.ex.awt.tree.ValidateableNode;
import consulo.ui.ex.tree.NodeDescriptor;
import consulo.ui.ex.tree.NodeDescriptorProvidingKey;
import consulo.util.dataholder.Key;
import consulo.util.lang.Comparing;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;

/**
 * The nodes of a structure view, whatever shows them.
 *
 * @author VISTALL
 * @since 2026-12-06
 */
public final class StructureViewNodes {
    /**
     * What was open and selected in the structure of the file, kept in its editor. What it is depends on what shows the
     * structure.
     */
    public static final Key<Object> STATE_KEY = Key.create("STRUCTURE_VIEW_STATE");

    private StructureViewNodes() {
    }

    public static void clearState(Project project) {
        for (FileEditor editor : FileEditorManager.getInstance(project).getAllEditors()) {
            editor.putUserData(STATE_KEY, null);
        }
    }

    public static TreeElementWrapper createWrapper(Project project, TreeElement value, TreeModel treeModel) {
        return new MyNodeWrapper(project, value, treeModel);
    }

    public static void registerPsiListener(Project project, Disposable disposable, Runnable onChange) {
        PsiManager psiManager = PsiManager.getInstance(project);
        UiThreadPsiTreeChangeListener.register(
            project,
            new MyPsiTreeChangeListener(psiManager.getModificationTracker(), onChange),
            disposable
        );
    }

    public static Object unwrapValue(Object o) {
        return unwrapElement(unwrapWrapper(o));
    }

    public static Object unwrapWrapper(Object o) {
        return o instanceof MyNodeWrapper nw ? nw.getValue() : o instanceof MyGroupWrapper gw ? gw.getValue() : o;
    }

    private static Object unwrapElement(Object o) {
        return o instanceof StructureViewTreeElement te ? te.getValue() : o;
    }

    public static int getMinimumExpandDepth(StructureViewModel structureViewModel) {
        StructureViewModel.ExpandInfoProvider provider =
            ObjectUtil.tryCast(structureViewModel, StructureViewModel.ExpandInfoProvider.class);

        return provider == null ? 2 : provider.getMinimumAutoExpandDepth();
    }

    /**
      * @return whether the node is opened by itself when its parent was: the root and what is right below it, and what the
      * model says
      */
    public static boolean isAutoExpandNode(NodeDescriptor nodeDescriptor, StructureViewModel.@Nullable ExpandInfoProvider provider) {
        if (provider != null) {
            Object value = unwrapWrapper(nodeDescriptor.getElement());
            if (value instanceof CustomRegionTreeElement) {
                return true;
            }
            else if (value instanceof StructureViewTreeElement te) {
                return provider.isAutoExpand(te);
            }
            else if (value instanceof GroupWrapper gw) {
                for (TreeElement treeElement : Objects.requireNonNull(gw.getValue()).getChildren()) {
                    if (treeElement instanceof StructureViewTreeElement ste && !provider.isAutoExpand(ste)) {
                        return false;
                    }
                }
            }
        }
        // expand root node & its immediate children
        NodeDescriptor parent = nodeDescriptor.getParentDescriptor();
        return parent == null || parent.getParentDescriptor() == null;
    }

    /**
     * @return what the node is found by when the user types, or null when it has no name
     */
    public static @Nullable String getSpeedSearchText(@Nullable Object node) {
        String text = node instanceof NodeDescriptor descriptor ? descriptor.getName() : Objects.toString(node, null);
        if (text == null) {
            return null;
        }

        Object value = unwrapWrapper(node);
        if (!(value instanceof PsiTreeElementBase element) || !element.isSearchInLocationString()) {
            return text;
        }

        String locationString = element.getLocationString();
        if (StringUtil.isEmpty(locationString)) {
            return text;
        }

        String locationPrefix = null;
        String locationSuffix = null;
        if (value instanceof LocationPresentation locationPresentation) {
            locationPrefix = locationPresentation.getLocationPrefix();
            locationSuffix = locationPresentation.getLocationSuffix();
        }
        return text
            + StringUtil.notNullize(locationPrefix, LocationPresentation.DEFAULT_LOCATION_PREFIX)
            + locationString
            + StringUtil.notNullize(locationSuffix, LocationPresentation.DEFAULT_LOCATION_SUFFIX);
    }

    private static class MyNodeWrapper extends TreeElementWrapper implements NodeDescriptorProvidingKey, ValidateableNode {

        private long myChildrenStamp = -1;
        private long myModificationCountForChildren;

        MyNodeWrapper(Project project, TreeElement value, TreeModel treeModel) {
            super(project, value, treeModel);
            myModificationCountForChildren = StructureViewFactoryEx.getInstanceEx(project).getActiveActionsModificationCount();
        }

        @Override
        public Object getKey() {
            StructureViewTreeElement element = (StructureViewTreeElement)getValue();
            if (element instanceof NodeDescriptorProvidingKey key) return key.getKey();
            Object value = element == null ? null : element.getValue();
            return value == null ? this : value;
        }

        @Override
        @RequiredReadAction
        public Collection<AbstractTreeNode> getChildren() {
            long modificationCount = StructureViewFactoryEx.getInstanceEx(myProject).getActiveActionsModificationCount();
            if (modificationCount != myModificationCountForChildren) {
                resetChildren();
                myModificationCountForChildren = modificationCount;
            }

            Object o = unwrapElement(getValue());
            long currentStamp = -1;
            if (o instanceof PsiElement elem) {
                if (!elem.isValid()) return Collections.emptyList();

                PsiFile file = elem.getContainingFile();
                if (file != null) {
                    currentStamp = file.getModificationStamp();
                }
            }
            else if (o instanceof ModificationTracker modTracker) {
                currentStamp = modTracker.getModificationCount();
            }
            if (myChildrenStamp != currentStamp) {
                resetChildren();
                myChildrenStamp = currentStamp;
            }
            try {
                return super.getChildren();
            }
            catch (IndexNotReadyException ignore) {
                return Collections.emptyList();
            }
        }

        @Override
        public boolean isAlwaysShowPlus() {
            StructureViewModel.ElementInfoProvider elementInfoProvider = getElementInfoProvider();
            return elementInfoProvider == null || elementInfoProvider.isAlwaysShowsPlus((StructureViewTreeElement)getValue());
        }

        @Override
        public boolean isAlwaysLeaf() {
            StructureViewModel.ElementInfoProvider elementInfoProvider = getElementInfoProvider();
            return elementInfoProvider != null && elementInfoProvider.isAlwaysLeaf((StructureViewTreeElement)getValue());
        }

        private StructureViewModel.@Nullable ElementInfoProvider getElementInfoProvider() {
            if (myTreeModel instanceof StructureViewModel.ElementInfoProvider eip) {
                return eip;
            }

            if (myTreeModel instanceof TreeModelWrapper tmw && tmw.getModel() instanceof StructureViewModel.ElementInfoProvider eip) {
                return eip;
            }

            return null;
        }

        @Override
        protected TreeElementWrapper createChildNode(TreeElement child) {
            return new MyNodeWrapper(myProject, child, myTreeModel);
        }

        @Override
        protected GroupWrapper createGroupWrapper(Project project, Group group, TreeModel treeModel) {
            return new MyGroupWrapper(project, group, treeModel);
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (o instanceof MyNodeWrapper nodeWrapper) {
                return Comparing.equal(unwrapElement(getValue()), unwrapElement(nodeWrapper.getValue()));
            }
            if (o instanceof StructureViewTreeElement treeElem) {
                return Comparing.equal(unwrapElement(getValue()), treeElem.getValue());
            }
            return false;
        }

        @Override
        public boolean isValid() {
            PsiTreeElementBase psi = getValue() instanceof PsiTreeElementBase elemBase ? elemBase : null;
            return psi == null || psi.isValid();
        }

        @Override
        public int hashCode() {
            Object o = unwrapElement(getValue());

            return o != null ? o.hashCode() : 0;
        }
    }

    private static class MyGroupWrapper extends GroupWrapper {
        MyGroupWrapper(Project project, Group group, TreeModel treeModel) {
            super(project, group, treeModel);
        }

        @Override
        protected TreeElementWrapper createChildNode(TreeElement child) {
            return new MyNodeWrapper(getProject(), child, myTreeModel);
        }

        @Override
        protected GroupWrapper createGroupWrapper(Project project, Group group, TreeModel treeModel) {
            return new MyGroupWrapper(project, group, treeModel);
        }

        @Override
        public boolean isAlwaysShowPlus() {
            return true;
        }
    }

    private static class MyPsiTreeChangeListener extends PsiTreeChangeAdapter {
        private final PsiModificationTracker myModificationTracker;
        private long myModificationCount;
        private final Runnable myOnChange;

        private MyPsiTreeChangeListener(PsiModificationTracker modificationTracker, Runnable onChange) {
            myModificationTracker = modificationTracker;
            myOnChange = onChange;
            myModificationCount = modificationTracker.getModificationCount();
        }

        @Override
        public void childRemoved(PsiTreeChangeEvent event) {
            PsiElement child = event.getOldChild();
            if (child instanceof PsiWhiteSpace) return; //optimization

            childrenChanged();
        }

        @Override
        public void childAdded(PsiTreeChangeEvent event) {
            PsiElement child = event.getNewChild();
            if (child instanceof PsiWhiteSpace) return; //optimization
            childrenChanged();
        }

        @Override
        public void childReplaced(PsiTreeChangeEvent event) {
            PsiElement oldChild = event.getOldChild();
            PsiElement newChild = event.getNewChild();
            if (oldChild instanceof PsiWhiteSpace && newChild instanceof PsiWhiteSpace) return; //optimization
            childrenChanged();
        }

        @Override
        public void childMoved(PsiTreeChangeEvent event) {
            childrenChanged();
        }

        @Override
        public void childrenChanged(PsiTreeChangeEvent event) {
            childrenChanged();
        }

        private void childrenChanged() {
            long newModificationCount = myModificationTracker.getModificationCount();
            if (newModificationCount == myModificationCount) return;
            myModificationCount = newModificationCount;
            myOnChange.run();
        }

        @Override
        public void propertyChanged(PsiTreeChangeEvent event) {
            childrenChanged();
        }
    }
}
