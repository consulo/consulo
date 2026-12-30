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
package consulo.sandboxPlugin.ide.coverage;

import consulo.application.ReadAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.execution.coverage.data.BranchCoverageImpl;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageLineImpl;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.execution.coverage.data.LineStatus;
import consulo.module.content.ProjectRootManager;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandFileType;
import consulo.util.io.FileUtil;
import consulo.util.lang.PatternUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Makes up the coverage of the sand files of a project. The coverage of a line follows only from its place among the
 * executable lines of the file, so every run records the same data.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public final class SandCoverageRecorder {
    /**
     * The files of the tests are not covered themselves.
     */
    private static final String TESTS_FILE_SUFFIX = "Tests";

    private SandCoverageRecorder() {
    }

    /**
     * Records the coverage, and a trace of the lines covered by each test next to it.
     *
     * @param includePattern mask of the names of the files, {@code null} for every file
     * @param testNames      empty if the run is not a run of tests
     */
    public static void record(Project project, Path dataFile, @Nullable String includePattern, List<String> testNames)
        throws IOException {
        CoverageProjectData data = new CoverageProjectDataImpl();
        Map<String, Map<String, List<Integer>>> traces = new LinkedHashMap<>();
        for (String testName : testNames) {
            traces.put(testName, new LinkedHashMap<>());
        }

        for (Map.Entry<String, String> entry : collectTexts(project, includePattern).entrySet()) {
            data.getOrCreateUnit(entry.getKey()).setLines(cover(entry.getKey(), entry.getValue(), testNames, traces));
        }

        SandCoverageDataFile.write(dataFile, data);
        writeTraces(getTracesDirectory(dataFile), traces);
    }

    static Path getTracesDirectory(Path dataFile) {
        return dataFile.resolveSibling(FileUtil.getNameWithoutExtension(dataFile.getFileName().toString()));
    }

    private static Map<String, String> collectTexts(Project project, @Nullable String includePattern) {
        Pattern include = StringUtil.isEmpty(includePattern) ? null : PatternUtil.fromMask(includePattern);
        return ReadAction.compute(() -> {
            Map<String, String> texts = new TreeMap<>();
            ProjectRootManager.getInstance(project).getFileIndex().iterateContent(file -> {
                if (isCoverable(file) && (include == null || include.matcher(file.getNameWithoutExtension()).matches())) {
                    Document document = FileDocumentManager.getInstance().getDocument(file);
                    if (document != null) {
                        texts.put(file.getPath(), document.getText());
                    }
                }
                return true;
            });
            return texts;
        });
    }

    static boolean isCoverable(VirtualFile file) {
        return !file.isDirectory()
            && file.getFileType() == SandFileType.INSTANCE
            && !file.getNameWithoutExtension().endsWith(TESTS_FILE_SUFFIX);
    }

    private static List<CoverageLine> cover(
        String path,
        String text,
        List<String> testNames,
        Map<String, Map<String, List<Integer>>> traces
    ) {
        List<CoverageLine> lines = new ArrayList<>();
        String[] rows = text.split("\n");
        int index = 0;
        for (int i = 0; i < rows.length; i++) {
            if (!isExecutable(rows[i])) {
                continue;
            }

            CoverageLineImpl line = new CoverageLineImpl(i + 1, null);
            List<String> coveringTests = testNames;
            switch (index % 5) {
                case 0 -> {
                    line.setHits(2);
                    line.setStatus(LineStatus.COVERED);
                }
                case 1 -> {
                    line.setHits(1);
                    line.setStatus(LineStatus.COVERED);
                }
                case 2 -> {
                    line.setHits(1);
                    line.setStatus(LineStatus.PARTIALLY_COVERED);
                    BranchCoverageImpl branch = new BranchCoverageImpl(2);
                    branch.touch(0);
                    line.addBranch(branch);
                }
                case 3 -> coveringTests = List.of();
                default -> {
                    line.setHits(1);
                    line.setStatus(LineStatus.COVERED);
                    if (!testNames.isEmpty()) {
                        String testName = testNames.get(index / 5 % testNames.size());
                        line.setUniqueTestName(testName);
                        coveringTests = List.of(testName);
                    }
                }
            }
            for (String testName : coveringTests) {
                traces.get(testName).computeIfAbsent(path, it -> new ArrayList<>()).add(line.getLineNumber());
            }
            SandCoverageDataFile.setLine(lines, line);
            index++;
        }
        return lines;
    }

    private static boolean isExecutable(String row) {
        String trimmed = row.trim();
        return !trimmed.isEmpty() && !trimmed.equals("{") && !trimmed.equals("}") && !trimmed.startsWith("//");
    }

    /**
     * The format of the traces is set by the platform, which reads them for the tests covering a line.
     */
    private static void writeTraces(Path directory, Map<String, Map<String, List<Integer>>> traces) throws IOException {
        FileUtil.delete(directory.toFile());
        if (traces.isEmpty()) {
            return;
        }
        Files.createDirectories(directory);
        for (Map.Entry<String, Map<String, List<Integer>>> trace : traces.entrySet()) {
            Path file = directory.resolve(FileUtil.sanitizeFileName(trace.getKey()) + ".tr");
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(file))) {
                out.writeInt(trace.getValue().size());
                for (Map.Entry<String, List<Integer>> unit : trace.getValue().entrySet()) {
                    out.writeUTF(unit.getKey());
                    out.writeInt(unit.getValue().size());
                    for (int line : unit.getValue()) {
                        out.writeInt(line);
                    }
                }
            }
        }
    }
}
