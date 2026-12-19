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
package consulo.compiler.util;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.util.AsyncFileService;
import consulo.compiler.CompileContext;
import consulo.compiler.localize.CompilerLocalize;
import consulo.language.content.LanguageContentFolderScopes;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.ModuleRootManager;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.util.io.CharsetToolkit;
import consulo.util.io.FileUtil;
import consulo.util.lang.function.ThrowingRunnable;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.util.VirtualFileUtil;

import java.io.File;
import java.io.FileFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * @author Jeka
 * @since 2002-01-03
 */
public class CompilerUtil {
    private static final Logger LOG = Logger.getInstance(CompilerUtil.class);

    public static long lastModified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        }
        catch (IOException ignored) {
            return -1L;
        }
    }

    public static String quotePath(String path) {
        if (path != null && path.indexOf(' ') != -1) {
            path = path.replaceAll("\\\\", "\\\\\\\\");
            path = '"' + path + '"';
        }
        return path;
    }

    public static void collectFiles(Collection<File> container, File rootDir, FileFilter fileFilter) {
        File[] files = rootDir.listFiles(fileFilter);
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                collectFiles(container, file, fileFilter);
            }
            else {
                container.add(file);
            }
        }
    }

    public static Map<Module, List<Path>> buildModuleToFilesMap(CompileContext context, Collection<Path> files) {
        //assertion: all files are different
        Map<Module, List<Path>> map = new HashMap<>();
        for (Path file : files) {
            Module module = context.getModuleByFile(file);

            if (module == null) {
                continue; // looks like file invalidated
            }

            List<Path> moduleFiles = map.get(module);
            if (moduleFiles == null) {
                moduleFiles = new ArrayList<>();
                map.put(module, moduleFiles);
            }
            moduleFiles.add(file);
        }
        return map;
    }

    /**
     * Refreshes files of any machine. Must not be called inside ReadAction.
     */
    public static void refreshFiles(Collection<Path> files) {
        if (!files.isEmpty()) {
            RefreshQueue.getInstance().refreshPaths(false, false, null, files);
        }
    }

    /**
     * Refreshes directories of any machine with their content. Must not be called inside ReadAction.
     */
    public static void refreshDirectories(Collection<Path> directories) {
        if (!directories.isEmpty()) {
            RefreshQueue.getInstance().refreshPaths(false, true, null, directories);
        }
    }

    public static void addLocaleOptions(List<String> commandLine, boolean launcherUsed) {
        // need to specify default encoding so that javac outputs messages in 'correct' language
        //noinspection HardCodedStringLiteral
        commandLine.add((launcherUsed ? "-J" : "") + "-D" + CharsetToolkit.FILE_ENCODING_PROPERTY + "=" + CharsetToolkit.getDefaultSystemCharset()
            .name());
        // javac's VM should use the same default locale that IDEA uses in order for javac to print messages in 'correct' language
        //noinspection HardCodedStringLiteral
        String lang = System.getProperty("user.language");
        if (lang != null) {
            //noinspection HardCodedStringLiteral
            commandLine.add((launcherUsed ? "-J" : "") + "-Duser.language=" + lang);
        }
        //noinspection HardCodedStringLiteral
        String country = System.getProperty("user.country");
        if (country != null) {
            //noinspection HardCodedStringLiteral
            commandLine.add((launcherUsed ? "-J" : "") + "-Duser.country=" + country);
        }
        //noinspection HardCodedStringLiteral
        String region = System.getProperty("user.region");
        if (region != null) {
            //noinspection HardCodedStringLiteral
            commandLine.add((launcherUsed ? "-J" : "") + "-Duser.region=" + region);
        }
    }

    public static <T extends Throwable> void runInContext(CompileContext context, LocalizeValue title, ThrowingRunnable<T> action) throws T {
        if (title != null) {
            context.getProgressIndicator().pushState();
            context.getProgressIndicator().setText2(title);
        }
        try {
            action.runWithException();
        }
        finally {
            if (title != null) {
                context.getProgressIndicator().popState();
            }
        }
    }

    public static void logDuration(String activityName, long duration) {
        LOG.info(activityName + " took " + duration + " ms: " + duration / 60000 + " min " + (duration % 60000) / 1000 + "sec");
    }

    /**
     * Clears output directories of any machine - the content goes, the directories stay (or we'll get rootsChanged() otherwise).
     */
    public static void clearOutputDirectories(Collection<Path> outputDirectories) {
        long start = System.currentTimeMillis();
        List<Path> pathsToDelete = new ArrayList<>(outputDirectories.size() * 2);
        for (Path outputDirectory : outputDirectories) {
            try (Stream<Path> children = Files.list(outputDirectory)) {
                children.forEach(pathsToDelete::add);
            }
            catch (NoSuchFileException | NotDirectoryException ignored) {
            }
            catch (IOException e) {
                LOG.warn("Cannot list " + outputDirectory, e);
            }
        }
        if (pathsToDelete.isEmpty()) {
            return;
        }

        Application.get().getInstance(AsyncFileService.class).asyncDelete(pathsToDelete.toArray(Path[]::new));

        // ensure output directories exist
        for (Path outputDirectory : outputDirectories) {
            try {
                Files.createDirectories(outputDirectory);
            }
            catch (IOException e) {
                LOG.warn("Cannot create " + outputDirectory, e);
            }
        }
        long clearStop = System.currentTimeMillis();

        refreshDirectories(outputDirectories);

        long refreshStop = System.currentTimeMillis();

        logDuration("Clearing output dirs", clearStop - start);
        logDuration("Refreshing output directories", refreshStop - clearStop);
    }

    @RequiredReadAction
    public static void computeIntersectingPaths(Project project, Collection<Path> outputPaths, Collection<Path> result) {
        for (Module module : ModuleManager.getInstance(project).getModules()) {
            ModuleRootManager rootManager = ModuleRootManager.getInstance(module);
            String[] sourceRootUrls = rootManager.getContentFolderUrls(LanguageContentFolderScopes.productionAndTest());
            for (Path outputPath : outputPaths) {
                String outputPathString = FileUtil.toSystemIndependentName(outputPath.toString());
                for (String sourceRootUrl : sourceRootUrls) {
                    String sourceRootPath = VirtualFileUtil.urlToPath(sourceRootUrl);
                    if (FileUtil.isAncestor(outputPathString, sourceRootPath, true)
                        || FileUtil.isAncestor(sourceRootPath, outputPathString, false)) {
                        result.add(outputPath);
                    }
                }
            }
        }
    }

    @RequiredUIAccess
    public static boolean askUserToContinueWithNoClearing(Project project, Collection<Path> affectedOutputPaths) {
        StringBuilder paths = new StringBuilder();
        for (Path affectedOutputPath : affectedOutputPaths) {
            if (paths.length() > 0) {
                paths.append(",\n");
            }
            paths.append(FileUtil.toSystemDependentName(affectedOutputPath.toString()));
        }
        int answer = Messages.showOkCancelDialog(project,
            CompilerLocalize.warningSourcesUnderOutputPaths(paths.toString()).get(),
            CommonLocalize.titleError().get(),
            UIUtil.getWarningIcon()
        );
        return answer == Messages.OK;
    }
}
