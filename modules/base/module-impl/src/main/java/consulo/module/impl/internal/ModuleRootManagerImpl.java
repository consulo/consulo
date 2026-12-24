/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

package consulo.module.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ApplicationManager;
import consulo.application.SideEffectGuard;
import consulo.application.progress.ProgressIndicator;
import consulo.content.ContentFolderTypeProvider;
import consulo.content.base.BinariesOrderRootType;
import consulo.content.base.SourcesOrderRootType;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.internal.BuildableRootsChangeRescanningInfo;
import consulo.module.content.ModifiableModelCommitter;
import consulo.module.content.ModuleFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.module.content.internal.ModuleRootManagerInternal;
import consulo.module.content.internal.OrderRootsCache;
import consulo.module.content.internal.ProjectRootManagerEx;
import consulo.module.content.internal.RootConfigurationAccessor;
import consulo.module.content.layer.*;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.module.content.layer.orderEntry.RootPolicy;
import consulo.module.extension.ModuleExtension;
import consulo.module.impl.internal.layer.RootModelImpl;
import consulo.module.impl.internal.layer.orderEntry.ModuleOrderEnumerator;
import consulo.project.Project;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;

import java.util.*;
import java.util.function.Predicate;

@Singleton
@ServiceImpl
public class ModuleRootManagerImpl implements ModuleRootManagerInternal, Disposable {
  private static final Logger LOG = Logger.getInstance(ModuleRootManagerImpl.class);

  private final Module myModule;
  private RootModelImpl myRootModel;
  private boolean myIsDisposed;
  private boolean isModuleAdded;
  private final OrderRootsCache myOrderRootsCache;
  private final Map<RootModelImpl, Throwable> myModelCreations = new HashMap<>();

  @Inject
  public ModuleRootManagerImpl(Module module) {
    myModule = module;
    myRootModel = new RootModelImpl(this);
    myOrderRootsCache = new OrderRootsCache(module);
  }

  
  @Override
  public Project getProject() {
    return myModule.getProject();
  }

  @Override
  
  public Module getModule() {
    return myModule;
  }

  @Override
  
  public ModuleFileIndex getFileIndex() {
    return myModule.getInstance(ModuleFileIndex.class);
  }

  @Override
  public void dispose() {
    myRootModel.dispose();
    myIsDisposed = true;

    if (Disposer.isDebugMode()) {
      Set<Map.Entry<RootModelImpl, Throwable>> entries = myModelCreations.entrySet();
      for (Map.Entry<RootModelImpl, Throwable> entry : new ArrayList<>(entries)) {
        System.err.println("***********************************************************************************************");
        System.err.println("***                        R O O T   M O D E L   N O T   D I S P O S E D                    ***");
        System.err.println("***********************************************************************************************");
        System.err.println("Created at:");
        entry.getValue().printStackTrace(System.err);
        entry.getKey().dispose();
      }
    }
  }

  @Override
  
  @RequiredReadAction
  public ModifiableRootModel getModifiableModel() {
    return getModifiableModel(new RootConfigurationAccessor());
  }

  
  @RequiredReadAction
  public ModifiableRootModel getModifiableModel(final RootConfigurationAccessor accessor) {
    SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.PROJECT_MODEL);
    ApplicationManager.getApplication().assertReadAccessAllowed();
    RootModelImpl model = new RootModelImpl(myRootModel, this, accessor) {
      @Override
      public void dispose() {
        super.dispose();
        if (Disposer.isDebugMode()) {
          myModelCreations.remove(this);
        }
      }
    };
    if (Disposer.isDebugMode()) {
      myModelCreations.put(model, new Throwable());
    }
    return model;
  }

  public void makeRootsChange(@RequiredReadAction Runnable runnable) {
    ProjectRootManagerEx projectRootManagerEx = (ProjectRootManagerEx)ProjectRootManager.getInstance(myModule.getProject());
    // IMPORTANT: should be the first listener!
    if (isModuleAdded) {
      projectRootManagerEx.makeRootsChange(runnable, BuildableRootsChangeRescanningInfo.newInstance().addModule(myModule).buildInfo());
    }
    else {
      projectRootManagerEx.makeRootsChange(runnable, false, false);
    }
  }

  public RootModelImpl getRootModel() {
    return myRootModel;
  }

  @Override
  public ContentEntry[] getContentEntries() {
    return myRootModel.getContentEntries();
  }

  @Override
  public boolean iterateContentEntries(Predicate<ContentEntry> processor) {
    return myRootModel.iterateContentEntries(processor);
  }

  @Override
  
  public OrderEntry[] getOrderEntries() {
    return myRootModel.getOrderEntries();
  }

  @RequiredWriteAction
  public void commitModel(RootModelImpl rootModel) {
    ApplicationManager.getApplication().assertWriteAccessAllowed();
    LOG.assertTrue(rootModel.myModuleRootManager == this);

    // committing an unchanged model through the module model would be a roots change without changed modules, which
    // means a total rescan of the project - external system imports commit every module on each project open
    if (!rootModel.isChanged()) {
      rootModel.dispose();
      return;
    }

    Project project = myModule.getProject();
    ModifiableModuleModel moduleModel = ModuleManager.getInstance(project).getModifiableModel();
    ModifiableModelCommitter.getInstance(getProject()).multiCommit(new ModifiableRootModel[]{rootModel}, moduleModel);
  }

  @Override
  
  public Module[] getDependencies() {
    return myRootModel.getModuleDependencies();
  }

  
  @Override
  public Module[] getDependencies(boolean includeTests) {
    return myRootModel.getModuleDependencies(includeTests);
  }

  
  @Override
  public Module[] getModuleDependencies() {
    return myRootModel.getModuleDependencies();
  }

  
  @Override
  public Module[] getModuleDependencies(boolean includeTests) {
    return myRootModel.getModuleDependencies(includeTests);
  }

  @Override
  public boolean isDependsOn(Module module) {
    return myRootModel.isDependsOn(module);
  }

  @Override
  
  public String[] getDependencyModuleNames() {
    return myRootModel.getDependencyModuleNames();
  }

  @Override
  public <T extends ModuleExtension> @Nullable T getExtension(Class<T> clazz) {
    return myRootModel.getExtension(clazz);
  }

  @Override
  public <T extends ModuleExtension> T getExtension(String key) {
    return myRootModel.getExtension(key);
  }

  @Override
  public <T extends ModuleExtension> List<T> getExtensions(Class<T> clazz) {
    return myRootModel.getExtensions(clazz);
  }

  @Override
  public <T extends ModuleExtension> @Nullable T getExtensionWithoutCheck(Class<T> clazz) {
    return myRootModel.getExtensionWithoutCheck(clazz);
  }

  @Override
  public <T extends ModuleExtension> @Nullable T getExtensionWithoutCheck(String key) {
    return myRootModel.getExtensionWithoutCheck(key);
  }

  
  @Override
  public List<ModuleExtension> getExtensions() {
    return myRootModel.getExtensions();
  }

  @Override
  public <R> R processOrder(RootPolicy<R> policy, R initialValue) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.processOrder(policy, initialValue);
  }

  
  @Override
  public OrderEnumerator orderEntries() {
    return new ModuleOrderEnumerator(myRootModel, myOrderRootsCache);
  }

  public static OrderRootsEnumerator getCachingEnumeratorForType(String type, Module module) {
    return getEnumeratorForType(type, module).usingCache();
  }

  private static OrderRootsEnumerator getEnumeratorForType(String type, Module module) {
    OrderEnumerator base = OrderEnumerator.orderEntries(module);
    if (BinariesOrderRootType.ID.equals(type)) {
      return base.exportedOnly().withoutModuleSourceEntries().recursively().classes();
    }
    else if (SourcesOrderRootType.ID.equals(type)) {
      return base.exportedOnly().recursively().sources();
    }
    return base.roots(type);
  }

  @Override
  public VirtualFile[] getContentRoots() {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getContentRoots();
  }

  @Override
  
  public String[] getContentRootUrls() {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getContentRootUrls();
  }

  
  @Override
  public String[] getContentFolderUrls(Predicate<ContentFolderTypeProvider> predicate) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getContentFolderUrls(predicate);
  }

  
  @Override
  public VirtualFile[] getContentFolderFiles(Predicate<ContentFolderTypeProvider> predicate) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getContentFolderFiles(predicate);
  }

  
  @Override
  public ContentFolder[] getContentFolders(Predicate<ContentFolderTypeProvider> predicate) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getContentFolders(predicate);
  }

  @Override
  
  public String[] getExcludeRootUrls() {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getExcludeRootUrls();
  }

  @Override
  
  public VirtualFile[] getExcludeRoots() {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getExcludeRoots();
  }

  @Override
  
  public String[] getSourceRootUrls() {
    return getSourceRootUrls(true);
  }

  
  @Override
  public String[] getSourceRootUrls(boolean includingTests) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getSourceRootUrls(includingTests);
  }

  @Override
  
  public VirtualFile[] getSourceRoots() {
    return getSourceRoots(true);
  }

  @Override
  
  public VirtualFile[] getSourceRoots(boolean includingTests) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getSourceRoots(includingTests);
  }

  
  @Override
  public ModuleRootLayer getCurrentLayer() {
    return myRootModel.getCurrentLayer();
  }

  
  @Override
  public String getCurrentLayerName() {
    return myRootModel.getCurrentLayerName();
  }

  @Override
  public @Nullable ModuleRootLayer findLayerByName(String name) {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.findLayerByName(name);
  }

  
  @Override
  public Map<String, ModuleRootLayer> getLayers() {
    LOG.assertTrue(!myIsDisposed);
    return myRootModel.getLayers();
  }

  public void moduleAdded() {
    isModuleAdded = true;
  }

  @Override
  public void dropCaches() {
    myOrderRootsCache.clearCache();
  }

  public void saveState(Element parent) {
    myRootModel.putState(parent);
  }

  @RequiredReadAction
  public void loadState(Element parent, @Nullable ProgressIndicator indicator) {
    loadState(parent, indicator, myRootModel != null);
  }

  @RequiredReadAction
  protected void loadState(Element element, @Nullable ProgressIndicator indicator, boolean throwEvent) {
    try {
      RootModelImpl newModel = new RootModelImpl(element, indicator, this, throwEvent);

      if (throwEvent) {
        makeRootsChange(() -> newModel.doCommitAndDispose());
      }
      else {
        myRootModel = newModel;
      }
    }
    catch (InvalidDataException e) {
      LOG.error(e);
    }
  }
}
