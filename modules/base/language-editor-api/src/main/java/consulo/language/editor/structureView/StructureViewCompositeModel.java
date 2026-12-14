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
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.tree.Filter;
import consulo.fileEditor.structureView.tree.NodeProvider;
import consulo.fileEditor.structureView.tree.ProvidingTreeModel;
import consulo.fileEditor.structureView.tree.TreeElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.navigation.ItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.JBIterable;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * @author Konstantin Bulenkov
 */
public class StructureViewCompositeModel extends StructureViewModelBase implements Disposable, StructureViewModel.ElementInfoProvider, StructureViewModel.ExpandInfoProvider {
    private final List<? extends StructureViewComposite.StructureViewDescriptor> myViews;

    public StructureViewCompositeModel(
        PsiFile file,
        @Nullable Editor editor,
        List<? extends StructureViewComposite.StructureViewDescriptor> views
    ) {
        super(file, editor, createRootNode(file, views));
        myViews = views;
    }

    private JBIterable<StructureViewModel> getModels() {
        return JBIterable.from(myViews).map(o -> o.structureModel);
    }

    @Override
    public Object getCurrentEditorElement() {
        return getModels().filterMap(o -> o.getCurrentEditorElement()).first();
    }

    private static StructureViewTreeElement createRootNode(
        PsiFile file,
        List<? extends StructureViewComposite.StructureViewDescriptor> views
    ) {
        JBIterable<TreeElement> children = JBIterable.from(views).map(o -> createTreeElementFromView(file, o));
        return new StructureViewTreeElement() {
            @Override
            public Object getValue() {
                return file;
            }

            @Override
            public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
                return Navigatable.navigationTo(request -> {
                    return file;
                });
            }

            @Override
            @RequiredReadAction
            public NavigateOptions calcNavigateOptions() {
                return file.calcNavigateOptions();
            }

            @Override
            public ItemPresentation getPresentation() {
                return file.getPresentation();
            }

            @Override
            public TreeElement[] getChildren() {
                List<TreeElement> elements = children.toList();
                return elements.toArray(TreeElement.EMPTY_ARRAY);
            }
        };
    }

    @Override
    public Collection<NodeProvider> getNodeProviders() {
        return getModels().filter(ProvidingTreeModel.class).flatMap(ProvidingTreeModel::getNodeProviders).toSet();
    }

    @Override
    public Filter[] getFilters() {
        Set<Filter> filters = getModels().flatMap(o -> JBIterable.of(o.getFilters())).toSet();
        return filters.toArray(Filter.EMPTY_ARRAY);
    }

    @Override
    public boolean isAlwaysShowsPlus(StructureViewTreeElement element) {
        for (ElementInfoProvider p : getModels().filter(ElementInfoProvider.class)) {
            if (p.isAlwaysShowsPlus(element)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAlwaysLeaf(StructureViewTreeElement element) {
        for (ElementInfoProvider p : getModels().filter(ElementInfoProvider.class)) {
            if (p.isAlwaysLeaf(element)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isAutoExpand(StructureViewTreeElement element) {
        if (element.getValue() instanceof StructureViewComposite.StructureViewDescriptor) {
            return true;
        }
        for (ExpandInfoProvider p : getModels().filter(ExpandInfoProvider.class)) {
            if (p.isAutoExpand(element)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isSmartExpand() {
        boolean result = false;
        for (ExpandInfoProvider p : getModels().filter(ExpandInfoProvider.class)) {
            if (!p.isSmartExpand()) {
                return false;
            }
            result = true;
        }
        return result;
    }

    private static TreeElement createTreeElementFromView(final PsiFile file, final StructureViewComposite.StructureViewDescriptor view) {
        return new StructureViewTreeElement() {
            @Override
            public Object getValue() {
                return view;
            }

            @Override
            public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
                return Navigatable.navigationTo(request -> {
                    return file;
                });
            }

            @Override
            @RequiredReadAction
            public NavigateOptions calcNavigateOptions() {
                return file.calcNavigateOptions();
            }

            @Override
            public ItemPresentation getPresentation() {
                return new ItemPresentation() {
                    @Override
                    public LocalizeValue getPresentableText() {
                        return view.title;
                    }

                    @Override
                    public @Nullable String getLocationString() {
                        return null;
                    }

                    @Override
                    public @Nullable Image getIcon() {
                        return view.icon;
                    }
                };
            }

            @Override
            public TreeElement[] getChildren() {
                return view.structureModel.getRoot().getChildren();
            }
        };
    }
}
