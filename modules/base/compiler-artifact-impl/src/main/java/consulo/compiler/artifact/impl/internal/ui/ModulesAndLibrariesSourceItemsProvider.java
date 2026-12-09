/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.compiler.artifact.impl.internal.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.compiler.artifact.Artifact;
import consulo.compiler.artifact.ArtifactUtil;
import consulo.compiler.artifact.element.FileCopyElementType;
import consulo.compiler.artifact.element.ModuleOutputElementTypeBase;
import consulo.compiler.artifact.element.PackagingElementFactory;
import consulo.compiler.artifact.element.PackagingElementType;
import consulo.compiler.artifact.ui.ArtifactEditorContext;
import consulo.compiler.artifact.ui.LibrarySourceItem;
import consulo.compiler.artifact.ui.PackagingSourceItem;
import consulo.compiler.artifact.ui.PackagingSourceItemsProvider;
import consulo.content.base.BinariesOrderRootType;
import consulo.content.library.Library;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.layer.ContentEntry;
import consulo.module.content.layer.ModuleRootModel;
import consulo.module.content.layer.orderEntry.DependencyScope;
import consulo.module.content.layer.orderEntry.LibraryOrderEntry;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.ref.SimpleReference;
import consulo.virtualFileSystem.VirtualFile;

import java.util.*;

/**
 * @author nik
 */
@ExtensionImpl(order = "first")
public class ModulesAndLibrariesSourceItemsProvider extends PackagingSourceItemsProvider {
    @Override
    @RequiredReadAction
    public Collection<? extends PackagingSourceItem> getSourceItems(
        ArtifactEditorContext editorContext,
        Artifact artifact,
        PackagingSourceItem parent
    ) {
        if (parent == null) {
            return createModuleItems(editorContext, artifact, ArrayUtil.EMPTY_STRING_ARRAY);
        }
        else if (parent instanceof ModuleGroupItem moduleGroupItem) {
            return createModuleItems(editorContext, artifact, moduleGroupItem.getPath());
        }
        else if (parent instanceof ModuleSourceItemGroup moduleSourceItemGroup) {
            return createClasspathItems(editorContext, artifact, moduleSourceItemGroup.getModule());
        }
        return Collections.emptyList();
    }

    private static Collection<? extends PackagingSourceItem> createClasspathItems(
        ArtifactEditorContext editorContext,
        Artifact artifact,
        Module module
    ) {
        List<PackagingSourceItem> items = new ArrayList<>();
        ModuleRootModel rootModel = editorContext.getModulesProvider().getRootModel(module);
        List<Library> libraries = new ArrayList<>();
        for (OrderEntry orderEntry : rootModel.getOrderEntries()) {
            if (orderEntry instanceof LibraryOrderEntry libraryEntry) {
                Library library = libraryEntry.getLibrary();
                DependencyScope scope = libraryEntry.getScope();
                if (library != null && scope.isForProductionRuntime()) {
                    libraries.add(library);
                }
            }
        }

        for (PackagingElementType element : PackagingElementFactory.getInstance(module.getProject()).getAllElementTypes()) {
            if (element instanceof ModuleOutputElementTypeBase) {
                ModuleOutputElementTypeBase moduleOutputType = (ModuleOutputElementTypeBase) element;
                boolean can = canAddModuleOutputType(editorContext, artifact, moduleOutputType, module);
                if (can) {
                    items.add(new ModuleOutputSourceItem(module, moduleOutputType));
                }
            }
        }

        for (Library library : getNotAddedLibraries(editorContext, artifact, libraries)) {
            items.add(new LibrarySourceItem(library));
        }
        return items;
    }

    @RequiredReadAction
    private static Collection<? extends PackagingSourceItem> createModuleItems(
        ArtifactEditorContext editorContext,
        Artifact artifact,
        String[] groupPath
    ) {
        Module[] modules = editorContext.getModulesProvider().getModules();
        List<PackagingSourceItem> items = new ArrayList<>();
        Set<String> groups = new HashSet<>();
        for (Module module : modules) {
            String[] path = ModuleManager.getInstance(editorContext.getProject()).getModuleGroupPath(module);
            if (path == null) {
                path = ArrayUtil.EMPTY_STRING_ARRAY;
            }

            if (Arrays.equals(path, groupPath)) {
                items.add(new ModuleSourceItemGroup(module));
            }
            else if (ArrayUtil.startsWith(path, groupPath)) {
                groups.add(path[groupPath.length]);
            }
        }
        for (String group : groups) {
            items.add(0, new ModuleGroupItem(ArrayUtil.append(groupPath, group)));
        }
        return items;
    }

    private static <T extends ModuleOutputElementTypeBase>
    boolean canAddModuleOutputType(ArtifactEditorContext context, Artifact artifact, T type, Module module) {
        SimpleReference<Boolean> find = new SimpleReference<>(true);
        ArtifactUtil.processPackagingElements(
            artifact,
            type,
            moduleOutputPackagingElement -> {
                if (moduleOutputPackagingElement.findModule(context) == module) {
                    find.set(false);
                }
                return true;
            },
            context,
            true
        );

        // if it already added - we cant add new
        if (!find.get()) {
            return false;
        }

        for (ContentEntry c : context.getModulesProvider().getRootModel(module).getContentEntries()) {
            if (c.getFolderFiles(LanguageContentFolderScopes.of(type.getContentFolderType())).length > 0) {
                return true;
            }
        }
        return false;
    }

    private static List<? extends Library> getNotAddedLibraries(
        ArtifactEditorContext context,
        Artifact artifact,
        List<Library> librariesList
    ) {
        Set<VirtualFile> roots = new HashSet<>();
        ArtifactUtil.processPackagingElements(
            artifact,
            FileCopyElementType.getInstance(),
            fileCopyPackagingElement -> {
                VirtualFile root = fileCopyPackagingElement.getLibraryRoot();
                if (root != null) {
                    roots.add(root);
                }
                return true;
            },
            context,
            true
        );
        List<Library> result = new ArrayList<>();
        for (Library library : librariesList) {
            if (!roots.containsAll(Arrays.asList(library.getFiles(BinariesOrderRootType.ID)))) {
                result.add(library);
            }
        }
        return result;
    }
}
