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

import consulo.execution.coverage.data.BranchCoverageImpl;
import consulo.execution.coverage.data.CoverageLine;
import consulo.execution.coverage.data.CoverageLineImpl;
import consulo.execution.coverage.data.CoverageProjectData;
import consulo.execution.coverage.data.CoverageProjectDataImpl;
import consulo.execution.coverage.data.CoverageUnit;
import consulo.execution.coverage.data.LineStatus;
import org.jspecify.annotations.Nullable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * The lines and the branches of a tracefile of LCOV, as described in {@code man geninfo}. Records which are not known, and lines
 * which cannot be read, are skipped.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
final class LcovReport {
    private static final String TEST_NAME = "TN:";
    private static final String SOURCE_FILE = "SF:";
    private static final String LINE = "DA:";
    private static final String BRANCH = "BRDA:";
    private static final String END = "end_of_record";

    private static final int LINES_TO_DETECT = 20;
    // a unit holds a list as long as its last line number
    private static final int MAX_LINE = 5_000_000;

    private static final class LineRecord {
        private int myHits;
        // outcomes by block and name
        private final Map<String, Map<String, Integer>> myBlocks = new LinkedHashMap<>();
    }

    private final Map<String, TreeMap<Integer, LineRecord>> myFiles = new LinkedHashMap<>();

    private LcovReport() {
    }

    static boolean isReport(Path file) {
        try (BufferedReader reader = open(file)) {
            for (int i = 0; i < LINES_TO_DETECT; i++) {
                String line = reader.readLine();
                if (line == null) {
                    return false;
                }
                if (line.startsWith(TEST_NAME) || line.startsWith(SOURCE_FILE)) {
                    return true;
                }
            }
            return false;
        }
        catch (IOException e) {
            return false;
        }
    }

    static LcovReport read(Path file) throws IOException {
        try (BufferedReader reader = open(file)) {
            return read(reader);
        }
    }

    private static BufferedReader open(Path file) throws IOException {
        // unlike the reader of Files, does not fail on a path in another encoding
        return new BufferedReader(new InputStreamReader(Files.newInputStream(file), StandardCharsets.UTF_8));
    }

    static LcovReport read(Reader source) throws IOException {
        LcovReport report = new LcovReport();
        BufferedReader reader = source instanceof BufferedReader buffered ? buffered : new BufferedReader(source);
        TreeMap<Integer, LineRecord> lines = null;
        String text;
        while ((text = reader.readLine()) != null) {
            String record = text.trim();
            if (record.startsWith(SOURCE_FILE)) {
                // a file has a record for every test which has run it
                lines = report.myFiles.computeIfAbsent(record.substring(SOURCE_FILE.length()).trim(), ignored -> new TreeMap<>());
            }
            else if (record.equals(END)) {
                lines = null;
            }
            else if (lines != null && record.startsWith(LINE)) {
                readLine(record.substring(LINE.length()), lines);
            }
            else if (lines != null && record.startsWith(BRANCH)) {
                readBranch(record.substring(BRANCH.length()), lines);
            }
        }
        return report;
    }

    /**
     * {@code line,hits[,checksum]}
     */
    private static void readLine(String data, TreeMap<Integer, LineRecord> lines) {
        String[] values = data.split(",");
        Integer line = parseLine(values[0]);
        if (line != null && values.length > 1) {
            LineRecord record = lines.computeIfAbsent(line, ignored -> new LineRecord());
            record.myHits = add(record.myHits, parseHits(values[1]));
        }
    }

    /**
     * {@code line,block,branch,hits}, where the branch may be an expression with commas in it, and the hits are {@code -} for a
     * block which was not reached.
     */
    private static void readBranch(String data, TreeMap<Integer, LineRecord> lines) {
        int lineEnd = data.indexOf(',');
        int blockEnd = data.indexOf(',', lineEnd + 1);
        int hitsStart = data.lastIndexOf(',');
        if (lineEnd < 0 || blockEnd < 0 || hitsStart <= blockEnd) {
            return;
        }
        Integer line = parseLine(data.substring(0, lineEnd));
        // the branches may be written before the lines, a line without hits of its own is dropped later
        if (line != null) {
            lines.computeIfAbsent(line, ignored -> {
                LineRecord record = new LineRecord();
                record.myHits = -1;
                return record;
            }).myBlocks
                .computeIfAbsent(data.substring(lineEnd + 1, blockEnd), ignored -> new LinkedHashMap<>())
                .merge(data.substring(blockEnd + 1, hitsStart), parseHits(data.substring(hitsStart + 1)), LcovReport::add);
        }
    }

    private static @Nullable Integer parseLine(String text) {
        try {
            int line = Integer.parseInt(text.trim());
            return line > 0 && line <= MAX_LINE ? line : null;
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseHits(String text) {
        try {
            // some tools write large counts as 1.5e+10
            return (int) Math.max(0, Double.parseDouble(text.trim()));
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int add(int first, int second) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, first) + second);
    }

    Collection<String> getPaths() {
        return Collections.unmodifiableCollection(myFiles.keySet());
    }

    /**
     * @param unitNames gives the name of the unit for a path of the report
     */
    CoverageProjectData toProjectData(Function<String, String> unitNames) {
        CoverageProjectData data = new CoverageProjectDataImpl();
        myFiles.forEach((path, records) -> {
            List<CoverageLine> lines = new ArrayList<>();
            records.forEach((number, record) -> {
                if (record.myHits >= 0) {
                    lines.addAll(Collections.nCopies(number - lines.size(), null));
                    lines.add(createLine(number, record));
                }
            });
            if (!lines.isEmpty()) {
                CoverageProjectData fileData = new CoverageProjectDataImpl();
                CoverageUnit unit = fileData.getOrCreateUnit(unitNames.apply(path));
                unit.setLines(lines);
                // two paths may lead to one file
                data.merge(fileData);
            }
        });
        return data;
    }

    private static CoverageLine createLine(int number, LineRecord record) {
        CoverageLineImpl line = new CoverageLineImpl(number, null);
        line.setHits(record.myHits);
        boolean allTaken = true;
        for (Map<String, Integer> outcomes : record.myBlocks.values()) {
            BranchCoverageImpl branch = new BranchCoverageImpl(outcomes.size());
            int outcome = 0;
            for (int hits : outcomes.values()) {
                branch.setHits(outcome++, hits);
            }
            line.addBranch(branch);
            allTaken &= !outcomes.containsValue(0);
        }
        line.setStatus(record.myHits == 0 ? LineStatus.NOT_COVERED : allTaken ? LineStatus.COVERED : LineStatus.PARTIALLY_COVERED);
        return line;
    }
}
