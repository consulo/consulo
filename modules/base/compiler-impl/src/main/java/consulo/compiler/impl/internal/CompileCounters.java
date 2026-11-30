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
package consulo.compiler.impl.internal;

import consulo.compiler.CompilerMessage;
import consulo.compiler.CompilerMessageCategory;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * @author VISTALL
 * @since 2026-02-24
 */
public class CompileCounters {
    public static final Key<CompileCounters> KEY = Key.of(CompileCounters.class);

    private static final int MAX_KEPT_PROBLEMS = 500;

    private Map<CompilerMessageCategory, AtomicInteger> myCounters = new ConcurrentHashMap<>();

    private Set<Path> myErrorFiles = ConcurrentHashMap.newKeySet();

    private final List<CompilerMessage> myProblems = new ArrayList<>();

    public void inc(CompilerMessageCategory category) {
        myCounters.computeIfAbsent(category, category1 -> new AtomicInteger()).incrementAndGet();
    }

    public int get(@Nullable CompilerMessageCategory category) {
        if (category == null) {
            int count = 0;
            for (AtomicInteger value : myCounters.values()) {
                count += value.get();
            }
            return count;
        }

        AtomicInteger val = myCounters.get(category);
        return val == null ? 0 : val.get();
    }

    public void addErrorFile(Path file) {
        myErrorFiles.add(file);
    }

    public Set<Path> getErrorFiles() {
        return myErrorFiles;
    }

    public void addProblem(CompilerMessage message) {
        synchronized (myProblems) {
            if (myProblems.size() < MAX_KEPT_PROBLEMS) {
                myProblems.add(message);
            }
        }
    }

    public List<CompilerMessage> getProblems() {
        synchronized (myProblems) {
            return new ArrayList<>(myProblems);
        }
    }
}
