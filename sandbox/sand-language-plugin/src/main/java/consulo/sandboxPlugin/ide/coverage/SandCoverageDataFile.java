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

import consulo.execution.coverage.data.BranchCoverage;
import consulo.execution.coverage.data.BranchCoverageImpl;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageLineImpl;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.data.LineStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The text format of the recorded sand coverage. A file is followed by its executable lines:
 * <pre>
 * file /project/main.sand
 * 3 2 COVERED - -
 * 4 1 PARTIALLY_COVERED 1,0 -
 * 7 1 COVERED - CalculatorTest.add
 * </pre>
 * A line holds its number, the hits, the status, the hits of each outcome of its branch, and the only test covering it.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
final class SandCoverageDataFile {
    private static final String FILE_PREFIX = "file ";
    private static final String NONE = "-";

    private SandCoverageDataFile() {
    }

    static void write(Path dataFile, CoverageProjectData data) throws IOException {
        StringBuilder text = new StringBuilder();
        for (CoverageUnit unit : data.getUnits()) {
            text.append(FILE_PREFIX).append(unit.getName()).append('\n');
            for (CoverageLine line : unit.getLines()) {
                if (line == null) {
                    continue;
                }
                String testName = line.getUniqueTestName();
                text.append(line.getLineNumber()).append(' ')
                    .append(line.getHits()).append(' ')
                    .append(line.getStatus()).append(' ')
                    .append(line.getBranches().isEmpty() ? NONE : writeBranch(line.getBranches().getFirst())).append(' ')
                    .append(testName == null ? NONE : testName).append('\n');
            }
        }
        Files.createDirectories(dataFile.getParent());
        Files.writeString(dataFile, text, StandardCharsets.UTF_8);
    }

    static CoverageProjectData read(Path dataFile) throws IOException {
        CoverageProjectData data = new CoverageProjectDataImpl();
        CoverageUnit unit = null;
        List<CoverageLine> lines = new ArrayList<>();
        for (String row : Files.readAllLines(dataFile, StandardCharsets.UTF_8)) {
            if (row.startsWith(FILE_PREFIX)) {
                if (unit != null) {
                    unit.setLines(lines);
                }
                unit = data.getOrCreateUnit(row.substring(FILE_PREFIX.length()));
                lines = new ArrayList<>();
                continue;
            }
            if (unit == null) {
                throw new IOException("Line without a file: " + row);
            }
            setLine(lines, readLine(row));
        }
        if (unit != null) {
            unit.setLines(lines);
        }
        return data;
    }

    /**
     * Puts the line at the index of its number, the lines without code stay {@code null}.
     */
    static void setLine(List<CoverageLine> lines, CoverageLine line) {
        int missing = line.getLineNumber() + 1 - lines.size();
        if (missing > 0) {
            lines.addAll(Collections.nCopies(missing, null));
        }
        lines.set(line.getLineNumber(), line);
    }

    private static CoverageLine readLine(String row) throws IOException {
        String[] parts = row.split(" ", 5);
        if (parts.length != 5) {
            throw new IOException("Unexpected line: " + row);
        }
        try {
            CoverageLineImpl line = new CoverageLineImpl(Integer.parseInt(parts[0]), null);
            line.setHits(Integer.parseInt(parts[1]));
            line.setStatus(LineStatus.valueOf(parts[2]));
            if (!NONE.equals(parts[3])) {
                line.addBranch(readBranch(parts[3]));
            }
            if (!NONE.equals(parts[4])) {
                line.setUniqueTestName(parts[4]);
            }
            return line;
        }
        catch (IllegalArgumentException e) {
            throw new IOException("Unexpected line: " + row, e);
        }
    }

    private static String writeBranch(BranchCoverage branch) {
        return IntStream.range(0, branch.getOutcomeCount())
            .mapToObj(outcome -> String.valueOf(branch.getHits(outcome)))
            .collect(Collectors.joining(","));
    }

    private static BranchCoverage readBranch(String text) {
        String[] hits = text.split(",");
        BranchCoverageImpl branch = new BranchCoverageImpl(hits.length);
        for (int outcome = 0; outcome < hits.length; outcome++) {
            int count = Integer.parseInt(hits[outcome]);
            for (int i = 0; i < count; i++) {
                branch.touch(outcome);
            }
        }
        return branch;
    }
}
