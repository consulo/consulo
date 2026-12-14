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
package consulo.language.editor.structureView;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.tree.TreeElement;
import consulo.localize.LocalizeValue;
import consulo.navigation.ItemPresentation;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;

import org.jspecify.annotations.Nullable;

/**
 * @author cdr
 */
public class StructureViewComposite implements StructureView {
    private final StructureViewDescriptor[] myStructureViews;

    public static class StructureViewDescriptor {
        public final LocalizeValue title;
        public final StructureViewModel structureModel;
        public final StructureView structureView;
        public final Image icon;

        public StructureViewDescriptor(LocalizeValue title, StructureView structureView, Image icon) {
            this.title = title;
            this.structureModel = structureView.getTreeModel();
            this.structureView = structureView;
            this.icon = icon;
        }

        @Deprecated
        @DeprecationInfo("Use variant with LocalizeValue")
        public StructureViewDescriptor(String title, StructureView structureView, Image icon) {
            this(LocalizeValue.ofNullable(title), structureView, icon);
        }

        public StructureViewDescriptor(LocalizeValue title, StructureViewModel structureModel, Image icon) {
            this.title = title;
            this.structureModel = structureModel;
            this.structureView = null;
            this.icon = icon;
        }

        @Deprecated
        @DeprecationInfo("Use variant with LocalizeValue")
        public StructureViewDescriptor(String title, StructureViewModel structureModel, Image icon) {
            this(LocalizeValue.ofNullable(title), structureModel, icon);
        }
    }

    public StructureViewComposite(StructureViewDescriptor... views) {
        myStructureViews = views;
        for (StructureViewDescriptor descriptor : views) {
            Disposer.register(this, descriptor.structureView);
        }
    }

    public boolean isOutdated() {
        return false;
    }

    public @Nullable StructureView getSelectedStructureView() {
        StructureViewDescriptor descriptor = ArrayUtil.getFirstElement(myStructureViews);
        return descriptor == null ? null : descriptor.structureView;
    }

    @Override
    public FileEditor getFileEditor() {
        StructureView view = getSelectedStructureView();
        return view == null ? null : view.getFileEditor();
    }

    @Override
    public boolean navigateToSelectedElement(boolean requestFocus) {
        StructureView view = getSelectedStructureView();
        return view != null && view.navigateToSelectedElement(requestFocus);
    }

    @Override
    public @Nullable Component getUIComponent() {
        StructureView view = getSelectedStructureView();
        return view == null ? null : view.getUIComponent();
    }

    @Override
    public void dispose() {
    }

    @Override
    public void centerSelectedRow() {
        StructureView view = getSelectedStructureView();
        if (view != null) {
            view.centerSelectedRow();
        }
    }

    @Override
    public void restoreState() {
        for (StructureViewDescriptor descriptor : myStructureViews) {
            descriptor.structureView.restoreState();
        }
    }

    @Override
    public void storeState() {
        for (StructureViewDescriptor descriptor : myStructureViews) {
            descriptor.structureView.storeState();
        }
    }

    @Override
    public void disableStoreState() {
        for (StructureViewDescriptor descriptor : myStructureViews) {
            descriptor.structureView.disableStoreState();
        }
    }

    public StructureViewDescriptor[] getStructureViews() {
        return myStructureViews;
    }

    @Override
    public StructureViewModel getTreeModel() {
        StructureView view = getSelectedStructureView();
        if (view != null) {
            return view.getTreeModel();
        }
        class M extends TextEditorBasedStructureViewModel implements StructureViewTreeElement, ItemPresentation {
            M() {
                super(null, null);
            }

            @Override
            public StructureViewTreeElement getRoot() {
                return this;
            }

            @Override
            public Object getValue() {
                return null;
            }

            @Override
            public ItemPresentation getPresentation() {
                return this;
            }

            @Override
            public TreeElement[] getChildren() {
                return EMPTY_ARRAY;
            }

            @Override
            public LocalizeValue getPresentableText() {
                return LocalizeValue.empty();
            }

            @Override
            public @Nullable String getLocationString() {
                return null;
            }

            @Override
            public @Nullable Image getIcon() {
                return null;
            }

            @Override
            public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
                return Navigatable.noNavigation();
            }

            @Override
            @RequiredReadAction
            public NavigateOptions calcNavigateOptions() {
                return NavigateOptions.NONE;
            }

        }
        return new M();
    }
}
