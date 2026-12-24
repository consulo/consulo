/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
import consulo.application.AccessRule;
import consulo.application.SideEffectGuard;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressIndicatorProvider;
import consulo.component.ProcessCanceledException;
import consulo.component.macro.PathMacroManager;
import consulo.component.messagebus.MessageBus;
import consulo.component.persist.PersistentStateComponentWithModificationTracker;
import consulo.component.store.internal.StateStorageException;
import consulo.component.util.ModificationTracker;
import consulo.component.util.graph.*;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.*;
import consulo.module.content.internal.BuildableRootsChangeRescanningInfo;
import consulo.module.content.ModifiableModelCommitter;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.internal.ModuleIconService;
import consulo.module.content.internal.ProjectRootManagerEx;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.module.event.ModuleListener;
import consulo.module.internal.ModuleManagerInternal;
import consulo.module.localize.ModuleLocalize;
import consulo.module.macro.ModulePathMacroManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.project.RootsChangeRescanningInfo;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Maps;
import consulo.util.dataholder.Key;
import consulo.util.interner.Interner;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.ExceptionUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.StandardFileSystems;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;

import java.util.*;

/**
 * @author max
 */
public abstract class ModuleManagerImpl extends ModuleManagerInternal implements PersistentStateComponentWithModificationTracker<Element>, ModificationTracker, Disposable {
    private static final Logger LOG = Logger.getInstance(ModuleManagerImpl.class);

    public static class ModuleLoadItem {
        private final String myDirUrl;
        private final String myName;
        private final UUID myId;
        private final String[] myGroups;
        private final Element myElement;

        public ModuleLoadItem(String name, UUID id, @Nullable String dirUrl, Element element) {
            myDirUrl = dirUrl;
            myId = id;
            myElement = element;

            if (name.contains(MODULE_GROUP_SEPARATOR)) {
                String[] split = name.split(MODULE_GROUP_SEPARATOR);
                myName = split[split.length - 1];
                myGroups = new String[split.length - 1];
                System.arraycopy(split, 0, myGroups, 0, myGroups.length);
            }
            else {
                myName = name;
                myGroups = null;
            }
        }

        public @Nullable String[] getGroups() {
            return myGroups;
        }

        public @Nullable String getDirUrl() {
            return myDirUrl;
        }

        
        public String getName() {
            return myName;
        }

        public UUID getId() {
            return myId;
        }

        
        public Element getElement() {
            return myElement;
        }
    }

    private static class ModuleGroupInterner {
        private final Interner<String> groups = Interner.createStringInterner();
        private final Map<String[], String[]> paths = Maps.newHashMap(new HashingStrategy<String[]>() {
            @Override
            public int hashCode(String[] object) {
                return Arrays.hashCode(object);
            }

            @Override
            public boolean equals(String[] o1, String[] o2) {
                return Arrays.equals(o1, o2);
            }
        });

        private void setModuleGroupPath(ModifiableModuleModel model, Module module, String[] group) {
            String[] cached = paths.get(group);
            if (cached == null) {
                cached = new String[group.length];
                for (int i = 0; i < group.length; i++) {
                    String g = group[i];
                    cached[i] = groups.intern(g);
                }
                paths.put(cached, cached);
            }
            model.setModuleGroupPath(module, cached);
        }
    }

    public static final Key<String> DISPOSED_MODULE_NAME = Key.create("DisposedNeverAddedModuleName");
    protected final Project myProject;
    protected final MessageBus myMessageBus;
    protected volatile ModuleModelImpl myModuleModel = new ModuleModelImpl();

    private static final String MODULE_GROUP_SEPARATOR = "/";

    private final List<ModuleLoadItem> myFailedModulePaths = new ArrayList<>();

    private List<ModuleLoadItem> myModuleLoadItems = Collections.emptyList();

    public static final String ELEMENT_MODULES = "modules";
    public static final String ELEMENT_MODULE = "module";

    private static final String ATTRIBUTE_DIRURL = "dirurl";
    private static final String ATTRIBUTE_NAME = "name";
    private static final String ATTRIBUTE_ID = "id";

    private long myModificationCount;

    private boolean myModuleIdsGenerated;

    public static ModuleManagerImpl getInstanceImpl(Project project) {
        return (ModuleManagerImpl) getInstance(project);
    }

    protected void cleanCachedStuff() {
        myCachedModuleComparator = null;
        myCachedSortedModules = null;
    }

    public ModuleManagerImpl(Project project) {
        myProject = project;
        myMessageBus = project.getMessageBus();
    }

    @Override
    public void dispose() {
        myModuleModel.disposeModel();
    }

    @Override
    public long getModificationCount() {
        return myModificationCount;
    }

    @Override
    public long getStateModificationCount() {
        return myModificationCount;
    }

    @Override
    @RequiredReadAction
    public Element getState() {
        Element e = new Element("state");
        getState0(e);
        return e;
    }

    @Override
    @RequiredWriteAction
    public void loadState(Element state) {
        Element modules = state.getChild(ELEMENT_MODULES);
        if (modules != null) {
            myModuleLoadItems = new ArrayList<>();
            Set<UUID> ids = new HashSet<>();
            for (Element moduleElement : modules.getChildren(ELEMENT_MODULE)) {
                String name = moduleElement.getAttributeValue(ATTRIBUTE_NAME);
                if (name == null) {
                    continue;
                }
                String dirUrl = moduleElement.getAttributeValue(ATTRIBUTE_DIRURL);

                UUID id = parseId(moduleElement.getAttributeValue(ATTRIBUTE_ID), name);
                if (id != null && !ids.add(id)) {
                    LOG.warn("Module '" + name + "' has the id " + id + " of another module, generating a new one");
                    id = null;
                }

                if (id == null) {
                    id = UUID.randomUUID();
                    ids.add(id);
                    moduleElement.setAttribute(ATTRIBUTE_ID, id.toString());
                    myModuleIdsGenerated = true;
                }

                myModuleLoadItems.add(new ModuleLoadItem(name, id, dirUrl, moduleElement));
            }
        }
        else {
            myModuleLoadItems = Collections.emptyList();
        }
    }

    private static @Nullable UUID parseId(@Nullable String value, String moduleName) {
        if (value == null) {
            return null;
        }

        try {
            return UUID.fromString(value);
        }
        catch (IllegalArgumentException e) {
            LOG.warn("Module '" + moduleName + "' has an invalid id '" + value + "', generating a new one");
            return null;
        }
    }

    @Override
    @RequiredUIAccess
    public void afterLoad(boolean first) {
        if (first) {
            doFirstModulesLoad();
            return;
        }

        // if file changed, load changes
        ModuleModelImpl model = new ModuleModelImpl(myModuleModel);
        // dispose not exists module
        for (Module module : model.getModules()) {
            ModuleLoadItem item = findModuleByUrl(module.getName(), module.getModuleDirUrl());
            if (item == null) {
                WriteAction.run(() -> model.disposeModule(module));
            }
        }

        loadModules(model, null, false);

        WriteAction.run(model::commit);
    }

    @RequiredUIAccess
    protected void doFirstModulesLoad() {
        loadModules(myModuleModel, null, true);
    }

    private @Nullable ModuleLoadItem findModuleByUrl(String name, @Nullable String url) {
        if (url == null) {
            for (ModuleLoadItem item : myModuleLoadItems) {
                if (item.getName().equals(name) && item.getDirUrl() == null) {
                    return item;
                }
            }
        }
        else {
            for (ModuleLoadItem item : myModuleLoadItems) {
                if (url.equals(item.getDirUrl())) {
                    return item;
                }
            }
        }
        return null;
    }

    @RequiredUIAccess
    protected void loadModules(ModuleModelImpl moduleModel, @Nullable ProgressIndicator indicator, boolean firstLoad) {
        if (myModuleLoadItems.isEmpty()) {
            return;
        }
        ModuleGroupInterner groupInterner = new ModuleGroupInterner();

        ProgressIndicator targetIndicator;
        if (indicator == null) {
            ProgressIndicator progressIndicator =
                myProject.isDefault() ? null : ProgressIndicatorProvider.getGlobalProgressIndicator();
            targetIndicator = progressIndicator;
            if (progressIndicator != null) {
                progressIndicator.setText(ModuleLocalize.messageLoadingModules());
                progressIndicator.setText2(LocalizeValue.empty());
            }
        }
        else {
            indicator.setText(ModuleLocalize.messageLoadingModules());
            indicator.setText2(LocalizeValue.empty());

            indicator.setFraction(0);
            indicator.setIndeterminate(false);

            targetIndicator = indicator;
        }

        myFailedModulePaths.clear();
        myFailedModulePaths.addAll(myModuleLoadItems);

        List<ModuleLoadingErrorDescription> errors = new ArrayList<>();

        int count = 1;
        for (ModuleLoadItem moduleLoadItem : myModuleLoadItems) {
            if (targetIndicator != null) {
                targetIndicator.checkCanceled();
            }

            if (indicator != null) {
                indicator.setFraction(count / (float) myModuleLoadItems.size());
            }

            try {
                Module module = moduleModel.loadModuleInternal(moduleLoadItem, firstLoad, targetIndicator);
                String[] groups = moduleLoadItem.getGroups();
                if (groups != null) {
                    groupInterner.setModuleGroupPath(moduleModel, module, groups); //model should be updated too
                }

                myFailedModulePaths.remove(moduleLoadItem);
            }
            catch (ProcessCanceledException e) {
                throw e;
            }
            catch (ModuleWithNameAlreadyExistsException | ModuleDirIsNotExistsException e) {
                LOG.warn(e);

                errors.add(ModuleLoadingErrorDescription.create(LocalizeValue.of(e), moduleLoadItem, this));
            }
            catch (Exception e) {
                LOG.warn(e);

                errors.add(ModuleLoadingErrorDescription.create(
                    ProjectLocalize.moduleCannotLoadError(moduleLoadItem.getName(), ExceptionUtil.getThrowableText(e)),
                    moduleLoadItem,
                    this
                ));
            }
            finally {
                count++;
            }
        }

        if (myModuleIdsGenerated) {
            myModuleIdsGenerated = false;
            myModificationCount++;
        }

        fireErrors(errors);
    }

    protected void fireModuleAdded(Module module) {
        myMessageBus.syncPublisher(ModuleListener.class).moduleAdded(myProject, module);
    }

    protected void fireModuleRemoved(Module module) {
        myMessageBus.syncPublisher(ModuleListener.class).moduleRemoved(myProject, module);
    }

    protected void fireBeforeModuleRemoved(Module module) {
        myMessageBus.syncPublisher(ModuleListener.class).beforeModuleRemoved(myProject, module);
    }

    protected void fireModulesRenamed(Map<Module, String> modulesWithOldNames) {
        if (!modulesWithOldNames.isEmpty()) {
            myMessageBus.syncPublisher(ModuleListener.class).modulesRenamed(myProject, modulesWithOldNames);
        }
    }

    private void fireErrors(List<ModuleLoadingErrorDescription> errors) {
        if (errors.isEmpty()) {
            return;
        }

        myModuleModel.myModulesCache = null;
        for (ModuleLoadingErrorDescription error : errors) {
            String dirUrl = error.getModuleLoadItem().getDirUrl();
            if (dirUrl == null) {
                continue;
            }
            Module module = myModuleModel.removeModuleByDirUrl(dirUrl);
            if (module != null) {
                myProject.getApplication().invokeLater(() -> Disposer.dispose(module));
            }
        }

        if (myProject.getApplication().isHeadlessEnvironment()) {
            throw new RuntimeException(errors.get(0).getDescription().get());
        }

        ProjectLoadingErrorsNotifier.getInstance(myProject).registerErrors(errors);
    }

    public void removeFailedModulePath(ModuleManagerImpl.ModuleLoadItem modulePath) {
        myFailedModulePaths.remove(modulePath);
    }

    
    @Override
    @RequiredReadAction
    public ModifiableModuleModel getModifiableModel() {
        SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.PROJECT_MODEL);
        myProject.getApplication().assertReadAccessAllowed();
        return new ModuleModelImpl(myModuleModel);
    }

    @RequiredReadAction
    public void getState0(Element element) {
        Element modulesElement = new Element(ELEMENT_MODULES);
        Module[] modules = getModules();

        for (Module module : modules) {
            Element moduleElement = new Element(ELEMENT_MODULE);
            String name = module.getName();
            String[] moduleGroupPath = getModuleGroupPath(module);
            if (moduleGroupPath != null) {
                name = StringUtil.join(moduleGroupPath, MODULE_GROUP_SEPARATOR) + MODULE_GROUP_SEPARATOR + name;
            }
            moduleElement.setAttribute(ATTRIBUTE_NAME, name);
            moduleElement.setAttribute(ATTRIBUTE_ID, module.getId().toString());
            String moduleDirUrl = module.getModuleDirUrl();
            if (moduleDirUrl != null) {
                moduleElement.setAttribute(ATTRIBUTE_DIRURL, moduleDirUrl);
            }

            ModuleRootManagerImpl moduleRootManager = (ModuleRootManagerImpl) ModuleRootManager.getInstance(module);
            moduleRootManager.saveState(moduleElement);

            collapseOrExpandMacros(module, moduleElement, true);

            modulesElement.addContent(moduleElement);
        }

        for (ModuleLoadItem failedModulePath : new ArrayList<>(myFailedModulePaths)) {
            Element clone = failedModulePath.getElement().clone();
            modulesElement.addContent(clone);
        }

        element.addContent(modulesElement);
    }

    /**
     * Method expand or collapse element children.  This is need because PathMacroManager affected to attributes to.
     * If dirurl equals file://$PROJECT_DIR$ it ill replace to  file://$MODULE_DIR$, and after restart it ill throw error directory not found
     */
    private static void collapseOrExpandMacros(Module module, Element element, boolean collapse) {
        PathMacroManager pathMacroManager = ModulePathMacroManager.getInstance(module);
        for (Element child : element.getChildren()) {
            if (collapse) {
                pathMacroManager.collapsePaths(child);
            }
            else {
                pathMacroManager.expandPaths(child);
            }
        }
    }

    
    @Override
    @RequiredWriteAction
    public Module newModule(String name, String dirPath, @Nullable UUID id) {
        myModificationCount++;
        ModifiableModuleModel modifiableModel = getModifiableModel();
        Module module = modifiableModel.newModule(name, dirPath, id);
        modifiableModel.commit();
        return module;
    }

    @Override
    @RequiredWriteAction
    public void disposeModule(Module module) {
        ModifiableModuleModel modifiableModel = getModifiableModel();
        modifiableModel.disposeModule(module);
        modifiableModel.commit();
    }

    
    @Override
    public Module[] getModules() {
        if (myModuleModel.myIsWritable) {
            myProject.getApplication().assertReadAccessAllowed();
        }
        return myModuleModel.getModules();
    }

    private Module[] myCachedSortedModules = null;

    
    @Override
    @RequiredReadAction
    public Module[] getSortedModules() {
        myProject.getApplication().assertReadAccessAllowed();
        deliverPendingEvents();
        if (myCachedSortedModules == null) {
            myCachedSortedModules = myModuleModel.getSortedModules();
        }
        return myCachedSortedModules;
    }

    @Override
    @RequiredReadAction
    public Module findModuleByName(String name) {
        myProject.getApplication().assertReadAccessAllowed();
        return myModuleModel.findModuleByName(name);
    }

    @Override
    @RequiredReadAction
    public @Nullable Module findModuleById(UUID id) {
        myProject.getApplication().assertReadAccessAllowed();
        return myModuleModel.findModuleById(id);
    }

    private Comparator<Module> myCachedModuleComparator = null;

    
    @Override
    @RequiredReadAction
    public Comparator<Module> moduleDependencyComparator() {
        myProject.getApplication().assertReadAccessAllowed();
        deliverPendingEvents();
        if (myCachedModuleComparator == null) {
            myCachedModuleComparator = myModuleModel.moduleDependencyComparator();
        }
        return myCachedModuleComparator;
    }

    protected void deliverPendingEvents() {
    }

    
    @Override
    @RequiredReadAction
    public Graph<Module> moduleGraph() {
        return moduleGraph(true);
    }

    
    @Override
    @RequiredReadAction
    public Graph<Module> moduleGraph(boolean includeTests) {
        myProject.getApplication().assertReadAccessAllowed();
        return myModuleModel.moduleGraph(includeTests);
    }

    @RequiredReadAction
    @Override
    
    public List<Module> getModuleDependentModules(Module module) {
        myProject.getApplication().assertReadAccessAllowed();
        return myModuleModel.getModuleDependentModules(module);
    }

    @Override
    @RequiredReadAction
    public boolean isModuleDependent(Module module, Module onModule) {
        myProject.getApplication().assertReadAccessAllowed();
        return myModuleModel.isModuleDependent(module, onModule);
    }

    @RequiredUIAccess
    public void projectOpened() {
        fireModulesAdded();
    }

    @RequiredUIAccess
    protected void fireModulesAdded() {
        for (Module module : myModuleModel.myModules) {
            fireModuleAddedInWriteAction(module);
        }
    }

    @RequiredUIAccess
    protected void fireModuleAddedInWriteAction(Module module) {
        myProject.getApplication().runWriteAction(() -> {
            ((ModuleEx) module).moduleAdded();
            fireModuleAdded(module);
        });
    }

    @RequiredWriteAction
    public static void commitModelWithRunnable(ModifiableModuleModel model, Runnable runnable) {
        commitModelWithRunnable(model, runnable, List.of());
    }

    @RequiredWriteAction
    public static void commitModelWithRunnable(ModifiableModuleModel model, Runnable runnable, Collection<Module> changedRootModules) {
        ((ModuleModelImpl) model).commitWithRunnable(runnable, changedRootModules);
    }

    
    protected abstract ModuleEx createModule(String name, UUID id, @Nullable String dirUrl, @Nullable ProgressIndicator progressIndicator);

    
    protected ModuleEx createAndLoadModule(
        ModuleLoadItem moduleLoadItem,
        ModuleModelImpl moduleModel,
        @Nullable ProgressIndicator progressIndicator
    ) {
        UUID id = moduleLoadItem.getId();
        Module moduleWithId = moduleModel.findModuleById(id);
        if (moduleWithId != null) {
            LOG.warn("Module '" + moduleLoadItem.getName() + "' has the id " + id + " of " + moduleWithId + ", generating a new one");
            id = UUID.randomUUID();
            myModuleIdsGenerated = true;
        }

        ModuleEx module = createModule(moduleLoadItem.getName(), id, moduleLoadItem.getDirUrl(), progressIndicator);
        moduleModel.initModule(module);

        collapseOrExpandMacros(module, moduleLoadItem.getElement(), false);

        ModuleRootManagerImpl moduleRootManager = (ModuleRootManagerImpl) ModuleRootManager.getInstance(module);
        AccessRule.read(() -> moduleRootManager.loadState(moduleLoadItem.getElement(), progressIndicator));

        return module;
    }

    public class ModuleModelImpl implements ModifiableModuleModel {
        public Set<Module> myModules = new LinkedHashSet<>();
        private Module[] myModulesCache;

        private final List<Module> myModulesToDispose = new ArrayList<>();
        private final Map<Module, String> myModuleToNewName = new HashMap<>();
        private final Map<String, Module> myNewNameToModule = new HashMap<>();
        private boolean myIsWritable;
        private Map<Module, String[]> myModuleGroupPath;

        ModuleModelImpl() {
            myIsWritable = false;
        }

        ModuleModelImpl(ModuleModelImpl that) {
            myModules.addAll(that.myModules);
            Map<Module, String[]> groupPath = that.myModuleGroupPath;
            if (groupPath != null) {
                myModuleGroupPath = new HashMap<>();
                myModuleGroupPath.putAll(that.myModuleGroupPath);
            }
            myIsWritable = true;
        }

        private void assertWritable() {
            LOG.assertTrue(myIsWritable, "Attempt to modify committed ModifiableModuleModel");
        }

        @Override
        
        public Module[] getModules() {
            if (myModulesCache == null) {
                myModulesCache = ContainerUtil.toArray(myModules, Module.ARRAY_FACTORY);
            }
            return myModulesCache;
        }

        private Module[] getSortedModules() {
            Module[] allModules = getModules().clone();
            Arrays.sort(allModules, moduleDependencyComparator());
            return allModules;
        }

        @Override
        public void renameModule(Module module, String newName) throws ModuleWithNameAlreadyExistsException {
            Module oldModule = getModuleByNewName(newName);
            myNewNameToModule.remove(myModuleToNewName.get(module));
            if (module.getName().equals(newName)) { // if renaming to itself, forget it altogether
                myModuleToNewName.remove(module);
                myNewNameToModule.remove(newName);
            }
            else {
                myModuleToNewName.put(module, newName);
                myNewNameToModule.put(newName, module);
            }

            if (oldModule != null) {
                throw new ModuleWithNameAlreadyExistsException(ProjectLocalize.moduleAlreadyExistsError(newName).get(), newName);
            }
        }

        @Override
        public Module getModuleToBeRenamed(String newName) {
            return myNewNameToModule.get(newName);
        }

        public @Nullable Module getModuleByNewName(String newName) {
            Module moduleToBeRenamed = getModuleToBeRenamed(newName);
            if (moduleToBeRenamed != null) {
                return moduleToBeRenamed;
            }
            Module moduleWithOldName = findModuleByName(newName);
            return myModuleToNewName.get(moduleWithOldName) == null ? moduleWithOldName : null;
        }

        @Override
        public String getNewName(Module module) {
            return myModuleToNewName.get(module);
        }

        
        @Override
        public Module newModule(String name, @Nullable String dirPath, @Nullable UUID id) {
            assertWritable();

            return newModuleByUrl(name, dirPath == null ? null : toDirUrl(dirPath), id);
        }

        @Override
        public Module newModule(String name, VirtualFile moduleDir, @Nullable UUID id) {
            assertWritable();

            return newModuleByUrl(name, moduleDir.getUrl(), id);
        }

        /**
         * The path is a path of the machine of the project.
         */
        private String toDirUrl(String dirPath) {
            Platform platform = myProject.getPlatform();
            if (platform != Platform.current()) {
                String url = VirtualFileManager.getInstance().getUrl(platform.fs().getPath(dirPath));
                if (url != null) {
                    return url;
                }
            }
            return VirtualFileManager.constructUrl(StandardFileSystems.FILE_PROTOCOL, dirPath);
        }

        private Module newModuleByUrl(String name, @Nullable String dirUrl, @Nullable UUID id) {
            ModuleEx moduleEx = null;
            if (dirUrl != null) {
                moduleEx = getModuleByDirUrl(dirUrl);
            }

            if (moduleEx == null) {
                moduleEx = createModule(name, newModuleId(name, id), dirUrl, null);
                initModule(moduleEx);
            }
            return moduleEx;
        }

        private UUID newModuleId(String name, @Nullable UUID id) {
            if (id == null) {
                return UUID.randomUUID();
            }

            Module moduleWithId = findModuleById(id);
            if (moduleWithId != null) {
                LOG.error("Module '" + name + "' requested the id " + id + " of " + moduleWithId + ", generating a new one");
                return UUID.randomUUID();
            }
            return id;
        }

        private @Nullable ModuleEx getModuleByDirUrl(String dirUrl) {
            for (Module module : myModules) {
                if (FileUtil.pathsEqual(dirUrl, module.getModuleDirUrl())) {
                    return (ModuleEx) module;
                }
            }
            return null;
        }

        private @Nullable Module removeModuleByDirUrl(String dirUrl) {
            Module toRemove = null;
            for (Module module : myModules) {
                if (FileUtil.pathsEqual(dirUrl, module.getModuleDirUrl())) {
                    toRemove = module;
                }
            }
            myModules.remove(toRemove);
            return toRemove;
        }

        @RequiredUIAccess
        private Module loadModuleInternal(ModuleLoadItem item, boolean firstLoad, @Nullable ProgressIndicator progressIndicator)
            throws ModuleWithNameAlreadyExistsException, ModuleDirIsNotExistsException, StateStorageException {

            String moduleName = item.getName();
            if (progressIndicator != null) {
                progressIndicator.setText2(moduleName);
            }

            if (firstLoad) {
                for (Module module : myModules) {
                    if (module.getName().equals(moduleName)) {
                        throw new ModuleWithNameAlreadyExistsException(
                            ProjectLocalize.moduleAlreadyExistsError(moduleName).get(),
                            moduleName
                        );
                    }
                }
            }

            ModuleEx oldModule = null;

            String dirUrl = item.getDirUrl();
            if (dirUrl != null) {
                VirtualFile moduleDir = VirtualFileManager.getInstance().refreshAndFindFileByUrl(dirUrl);

                if (moduleDir == null || !moduleDir.exists() || !moduleDir.isDirectory()) {
                    throw new ModuleDirIsNotExistsException(ProjectLocalize.moduleDirDoesNotExistError(
                        FileUtil.toSystemDependentName(VirtualFileManager.extractPath(dirUrl))
                    ).get());
                }

                oldModule = getModuleByDirUrl(moduleDir.getUrl());
            }

            if (oldModule == null) {
                oldModule = createAndLoadModule(item, this, progressIndicator);
            }
            else {
                collapseOrExpandMacros(oldModule, item.getElement(), false);

                ModuleRootManagerImpl moduleRootManager = (ModuleRootManagerImpl) ModuleRootManager.getInstance(oldModule);

                moduleRootManager.loadState(item.getElement(), progressIndicator);
            }
            return oldModule;
        }

        private void initModule(ModuleEx module) {
            myModulesCache = null;
            myModules.add(module);

            module.initNotLazyServices();
        }

        @Override
        public void disposeModule(Module module) {
            assertWritable();
            myModulesCache = null;
            if (myModules.contains(module)) {
                myModules.remove(module);
                myModulesToDispose.add(module);
            }
            if (myModuleGroupPath != null) {
                myModuleGroupPath.remove(module);
            }
        }

        @Override
        public Module findModuleByName(String name) {
            for (Module module : myModules) {
                if (!module.isDisposed() && module.getName().equals(name)) {
                    return module;
                }
            }
            return null;
        }

        @Override
        public @Nullable Module findModuleById(UUID id) {
            for (Module module : myModules) {
                if (!module.isDisposed() && module.getId().equals(id)) {
                    return module;
                }
            }
            return null;
        }

        private Comparator<Module> moduleDependencyComparator() {
            DFSTBuilder<Module> builder = new DFSTBuilder<>(moduleGraph(true));
            return builder.comparator();
        }

        private Graph<Module> moduleGraph(final boolean includeTests) {
            return GraphGenerator.generate(CachingSemiGraph.cache(new InboundSemiGraph<Module>() {
                @Override
                public Collection<Module> getNodes() {
                    return myModules;
                }

                @Override
                public Iterator<Module> getIn(Module m) {
                    Module[] dependentModules = ModuleRootManager.getInstance(m).getDependencies(includeTests);
                    return Arrays.asList(dependentModules).iterator();
                }
            }));
        }

        
        private List<Module> getModuleDependentModules(Module module) {
            List<Module> result = new ArrayList<>();
            for (Module aModule : myModules) {
                if (isModuleDependent(aModule, module)) {
                    result.add(aModule);
                }
            }
            return result;
        }

        private boolean isModuleDependent(Module module, Module onModule) {
            return ModuleRootManager.getInstance(module).isDependsOn(onModule);
        }

        @Override
        @RequiredWriteAction
        public void commit() {
            ModifiableRootModel[] rootModels = new ModifiableRootModel[0];
            ModifiableModelCommitter.getInstance(myProject).multiCommit(rootModels, this);
        }

        @RequiredWriteAction
        public void commitWithRunnable(Runnable runnable, Collection<Module> changedRootModules) {
            commitModel(this, runnable, changedRootModules);
            clearRenamingStuff();
        }

        private void clearRenamingStuff() {
            myModuleToNewName.clear();
            myNewNameToModule.clear();
        }

        @Override
        @RequiredWriteAction
        public void dispose() {
            assertWritable();
            myProject.getApplication().assertWriteAccessAllowed();
            Collection<Module> list = myModuleModel.myModules;
            Collection<Module> thisModules = myModules;
            for (Module thisModule : thisModules) {
                if (!list.contains(thisModule)) {
                    Disposer.dispose(thisModule);
                }
            }
            for (Module moduleToDispose : myModulesToDispose) {
                if (!list.contains(moduleToDispose)) {
                    Disposer.dispose(moduleToDispose);
                }
            }
            clearRenamingStuff();
        }

        @Override
        public boolean isChanged() {
            if (!myIsWritable) {
                return false;
            }
            Set<Module> thisModules = new HashSet<>(myModules);
            Set<Module> thatModules = new HashSet<>(myModuleModel.myModules);
            return !thisModules.equals(thatModules) || !Comparing.equal(myModuleModel.myModuleGroupPath, myModuleGroupPath);
        }

        private void disposeModel() {
            myModulesCache = null;
            for (Module module : myModules) {
                Disposer.dispose(module);
            }
            myModules.clear();
            myModuleGroupPath = null;
        }

        @Override
        public @Nullable String[] getModuleGroupPath(Module module) {
            return myModuleGroupPath == null ? null : myModuleGroupPath.get(module);
        }

        @Override
        public boolean hasModuleGroups() {
            return myModuleGroupPath != null && !myModuleGroupPath.isEmpty();
        }

        @Override
        public void setModuleGroupPath(Module module, String[] groupPath) {
            if (myModuleGroupPath == null) {
                myModuleGroupPath = new HashMap<>();
            }
            if (groupPath == null) {
                myModuleGroupPath.remove(module);
            }
            else {
                myModuleGroupPath.put(module, groupPath);
            }
        }
    }

    @RequiredWriteAction
    private void commitModel(ModuleModelImpl moduleModel, Runnable runnable, Collection<Module> changedRootModules) {
        myModuleModel.myModulesCache = null;
        myModificationCount++;
        myProject.getApplication().assertWriteAccessAllowed();
        Collection<Module> oldModules = myModuleModel.myModules;
        Collection<Module> newModules = moduleModel.myModules;
        List<Module> removedModules = new ArrayList<>(oldModules);
        removedModules.removeAll(newModules);
        List<Module> addedModules = new ArrayList<>(newModules);
        addedModules.removeAll(oldModules);

        RootsChangeRescanningInfo info;
        if (!addedModules.isEmpty() || !changedRootModules.isEmpty()) {
            BuildableRootsChangeRescanningInfo builder = BuildableRootsChangeRescanningInfo.newInstance();
            for (Module addedModule : addedModules) {
                builder.addModule(addedModule);
            }
            for (Module changedRootModule : changedRootModules) {
                builder.addModule(changedRootModule);
            }
            info = builder.buildInfo();
        }
        else if (!removedModules.isEmpty()) {
            info = RootsChangeRescanningInfo.NO_RESCAN_NEEDED;
        }
        else {
            info = RootsChangeRescanningInfo.TOTAL_RESCAN;
        }

        ProjectRootManagerEx.getInstanceEx(myProject).makeRootsChange(
            () -> {
                for (Module removedModule : removedModules) {
                    fireBeforeModuleRemoved(removedModule);
                    cleanCachedStuff();
                }

                List<Module> neverAddedModules = new ArrayList<>(moduleModel.myModulesToDispose);
                neverAddedModules.removeAll(myModuleModel.myModules);
                for (Module neverAddedModule : neverAddedModules) {
                    neverAddedModule.putUserData(DISPOSED_MODULE_NAME, neverAddedModule.getName());
                    Disposer.dispose(neverAddedModule);
                }

                if (runnable != null) {
                    runnable.run();
                }

                Map<Module, String> modulesToNewNamesMap = moduleModel.myModuleToNewName;
                Set<Module> modulesToBeRenamed = modulesToNewNamesMap.keySet();
                modulesToBeRenamed.removeAll(moduleModel.myModulesToDispose);
                Map<Module, String> modulesWithOldNames = new LinkedHashMap<>();
                for (Module moduleToBeRenamed : modulesToBeRenamed) {
                    ModuleEx module = (ModuleEx) moduleToBeRenamed;
                    moduleModel.myModules.remove(moduleToBeRenamed);
                    modulesWithOldNames.put(module, module.getName());
                    module.rename(modulesToNewNamesMap.get(moduleToBeRenamed));
                    moduleModel.myModules.add(module);
                }

                moduleModel.myIsWritable = false;
                myModuleModel = moduleModel;

                for (Module module : removedModules) {
                    fireModuleRemoved(module);
                    cleanCachedStuff();
                    Disposer.dispose(module);
                    cleanCachedStuff();
                }

                for (Module addedModule : addedModules) {
                    ((ModuleEx) addedModule).moduleAdded();
                    cleanCachedStuff();
                    fireModuleAdded(addedModule);
                    cleanCachedStuff();
                }
                cleanCachedStuff();
                fireModulesRenamed(modulesWithOldNames);
                cleanCachedStuff();
            },
            info
        );
    }

    @Override
    @RequiredReadAction
    public String[] getModuleGroupPath(Module module) {
        return myModuleModel.getModuleGroupPath(module);
    }

    
    @Override
    public Image getModuleIcon(@Nullable Module module) {
        if (module == null) {
            return PlatformIconGroup.actionsHelp();
        }
        return ModuleIconService.getInstance(myProject).getIcon(module);
    }

    public void setModuleGroupPath(Module module, String[] groupPath) {
        myModuleModel.setModuleGroupPath(module, groupPath);
    }
}
