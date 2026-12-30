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
package consulo.execution.coverage.impl.internal.lcov;

import consulo.util.io.FileUtil;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds the files of a report in the project. The paths of a report are absolute or relative to the directory the tool was run in,
 * and those of a build server start with a directory which does not exist here.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class LcovPathResolver {
    private static final Pattern ABSOLUTE = Pattern.compile("/.*|[A-Za-z]:/.*");
    // a name alone would be found in a wrong place too often
    private static final int MIN_COMMON_NAMES = 2;

    private final Set<Path> myRoots = new LinkedHashSet<>();
    // directories of another machine to the ones they stand for
    private final Map<String, Path> myForeignRoots = new LinkedHashMap<>();

    /**
     * @param reportFile the directories it is in are tried from the nearest one, a report of a subproject is usually inside of it
     * @param roots      the base directory of the project first, and then the other places its files may be in
     */
    LcovPathResolver(Path reportFile, List<Path> roots) {
        Path base = roots.isEmpty() ? null : roots.getFirst();
        for (Path directory = reportFile.getParent(); base != null && directory != null && directory.startsWith(base);
             directory = directory.getParent()) {
            myRoots.add(directory);
        }
        myRoots.addAll(roots);
    }

    /**
     * @return the path of the file for every path of the report, the same one if there is no such file
     */
    Map<String, String> resolve(Collection<String> reportPaths) {
        Map<String, String> result = new HashMap<>();
        Set<String> unknown = new LinkedHashSet<>();
        for (String reportPath : reportPaths) {
            String path = FileUtil.toSystemIndependentName(reportPath);
            Path file = findFile(path);
            if (file == null) {
                unknown.add(reportPath);
            }
            result.put(reportPath, file == null ? path : toString(file));
        }
        // a file right in the root of the project is found only by the root the other files have told
        for (String reportPath : unknown) {
            Path file = findInForeignRoots(FileUtil.toSystemIndependentName(reportPath));
            if (file != null) {
                result.put(reportPath, toString(file));
            }
        }
        return result;
    }

    private static String toString(Path file) {
        return FileUtil.toSystemIndependentName(file.toString());
    }

    private @Nullable Path findFile(String path) {
        if (!ABSOLUTE.matcher(path).matches()) {
            return findInRoots(path);
        }

        Path file = existing(null, path);
        if (file == null) {
            file = findInForeignRoots(path);
        }
        return file == null ? findBySuffix(path) : file;
    }

    private @Nullable Path findInRoots(String relativePath) {
        for (Path root : myRoots) {
            Path file = existing(root, relativePath);
            if (file != null) {
                return file;
            }
        }
        return null;
    }

    private @Nullable Path findInForeignRoots(String path) {
        for (Map.Entry<String, Path> entry : myForeignRoots.entrySet()) {
            if (path.startsWith(entry.getKey())) {
                Path file = existing(entry.getValue(), path.substring(entry.getKey().length()));
                if (file != null) {
                    return file;
                }
            }
        }
        return null;
    }

    private @Nullable Path findBySuffix(String path) {
        String[] names = path.split("/");
        int start = path.indexOf('/') + 1;
        for (int i = 1; i <= names.length - MIN_COMMON_NAMES; i++) {
            String suffix = path.substring(start);
            for (Path root : myRoots) {
                Path file = existing(root, suffix);
                if (file != null) {
                    myForeignRoots.put(path.substring(0, start), root);
                    return file;
                }
            }
            start = path.indexOf('/', start) + 1;
        }
        return null;
    }

    private static @Nullable Path existing(@Nullable Path root, String path) {
        try {
            Path file = (root == null ? Path.of(path) : root.resolve(path)).normalize();
            return Files.isRegularFile(file) ? file : null;
        }
        catch (InvalidPathException e) {
            return null;
        }
    }
}
