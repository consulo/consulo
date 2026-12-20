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
package consulo.ide.impl.idea.ide.impl;

import consulo.annotation.access.RequiredReadAction;
import consulo.content.ContentIterator;
import consulo.content.base.ExcludedContentFolderTypeProvider;
import consulo.module.ModifiableModuleModel;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.ModifiableModelCommitter;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.module.content.layer.ContentEntry;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import consulo.virtualFileSystem.util.VirtualFileVisitor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * @author max
 */
public class PatchProjectUtil {
    private PatchProjectUtil() {
    }

    @RequiredReadAction
    public static void patchProject(Project project) {
        Map<Pattern, Set<Pattern>> excludePatterns = loadPatterns("idea.exclude.patterns");
        Map<Pattern, Set<Pattern>> includePatterns = loadPatterns("idea.include.patterns");

        if (excludePatterns.isEmpty() && includePatterns.isEmpty()) {
            return;
        }
        ProjectFileIndex index = ProjectRootManager.getInstance(project).getFileIndex();
        ModifiableModuleModel modulesModel = ModuleManager.getInstance(project).getModifiableModel();
        Module[] modules = modulesModel.getModules();
        ModifiableRootModel[] models = new ModifiableRootModel[modules.length];
        for (int i = 0; i < modules.length; i++) {
            models[i] = ModuleRootManager.getInstance(modules[i]).getModifiableModel();
            int idx = i;
            ContentEntry[] contentEntries = models[i].getContentEntries();
            for (ContentEntry contentEntry : contentEntries) {
                VirtualFile contentRoot = contentEntry.getFile();
                if (contentRoot == null) {
                    continue;
                }
                Set<VirtualFile> included = new HashSet<>();
                iterate(contentRoot,
                    fileOrDir -> {
                        String relativeName = VirtualFileUtil.getRelativePath(fileOrDir, contentRoot, '/');
                        for (Pattern module : excludePatterns.keySet()) {
                            if (module == null || module.matcher(modules[idx].getName()).matches()) {
                                Set<Pattern> dirPatterns = excludePatterns.get(module);
                                for (Pattern pattern : dirPatterns) {
                                    if (pattern.matcher(relativeName).matches()) {
                                        contentEntry.addFolder(fileOrDir, ExcludedContentFolderTypeProvider.getInstance());
                                        return false;
                                    }
                                }
                            }
                        }
                        if (includePatterns.isEmpty()) {
                            return true;
                        }
                        for (Pattern module : includePatterns.keySet()) {
                            if (module == null || module.matcher(modules[idx].getName()).matches()) {
                                Set<Pattern> dirPatterns = includePatterns.get(module);
                                for (Pattern pattern : dirPatterns) {
                                    if (pattern.matcher(relativeName).matches()) {
                                        included.add(fileOrDir);
                                        return true;
                                    }
                                }
                            }
                        }
                        return true;
                    }, index
                );
                processIncluded(contentEntry, included);
            }
        }

        project.getApplication().runWriteAction(() -> ModifiableModelCommitter.getInstance(project).multiCommit(models, modulesModel));
    }

    public static void processIncluded(ContentEntry contentEntry, Set<VirtualFile> included) {
        if (included.isEmpty()) {
            return;
        }
        Set<VirtualFile> parents = new HashSet<>();
        for (VirtualFile file : included) {
            if (Comparing.equal(file, contentEntry.getFile())) {
                return;
            }
            VirtualFile parent = file.getParent();
            if (parent == null || parents.contains(parent)) {
                continue;
            }
            parents.add(parent);
            for (VirtualFile toExclude : parent.getRequiredChildren()) {  // if it will ever dead-loop on symlink blame anna.kozlova
                boolean toExcludeSibling = true;
                for (VirtualFile includeRoot : included) {
                    if (VirtualFileUtil.isAncestor(toExclude, includeRoot, false)) {
                        toExcludeSibling = false;
                    }
                }
                if (toExcludeSibling) {
                    contentEntry.addFolder(toExclude, ExcludedContentFolderTypeProvider.getInstance());
                }
            }
        }
        processIncluded(contentEntry, parents);
    }

    public static void iterate(VirtualFile contentRoot, final ContentIterator iterator, final ProjectFileIndex idx) {
        VirtualFileUtil.visitChildrenRecursively(contentRoot, new VirtualFileVisitor() {
            @Override
            public boolean visitFile(VirtualFile file) {
                if (!iterator.processFile(file)) {
                    return false;
                }
                if (idx.getModuleForFile(file) == null) {
                    return false;  // already excluded
                }
                return true;
            }
        });
    }

    public static Map<Pattern, Set<Pattern>> loadPatterns(String propertyKey) {
        Map<Pattern, Set<Pattern>> result = new HashMap<>();
        String patterns = System.getProperty(propertyKey);
        if (patterns != null) {
            String[] pathPatterns = patterns.split(";");
            for (String excludedPattern : pathPatterns) {
                String module = null;
                int idx = 0;
                if (excludedPattern.startsWith("[")) {
                    idx = excludedPattern.indexOf("]") + 1;
                    module = excludedPattern.substring(1, idx - 1);
                }
                Pattern modulePattern = module != null ? Pattern.compile(StringUtil.replace(module, "*", ".*")) : null;
                Pattern pattern = Pattern.compile(FileUtil.convertAntToRegexp(excludedPattern.substring(idx)));
                Set<Pattern> dirPatterns = result.get(modulePattern);
                if (dirPatterns == null) {
                    dirPatterns = new HashSet<>();
                    result.put(modulePattern, dirPatterns);
                }
                dirPatterns.add(pattern);
            }
        }
        return result;
    }
}