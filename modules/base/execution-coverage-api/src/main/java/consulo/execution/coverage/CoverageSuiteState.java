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
package consulo.execution.coverage;

import com.dslplatform.json.CompiledJson;
import consulo.util.xml.serializer.annotation.AbstractCollection;
import consulo.util.xml.serializer.annotation.Attribute;
import consulo.util.xml.serializer.annotation.Property;
import consulo.util.xml.serializer.annotation.Tag;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A saved coverage suite. What only one engine knows of goes into {@link #options}.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@CompiledJson
@Tag("SUITE")
public class CoverageSuiteState {
    /**
     * Relative to the system directory if the file is inside it.
     */
    @Attribute("FILE_PATH")
    public @Nullable String filePath;

    @Attribute("NAME")
    public @Nullable String name;

    @Attribute("MODIFIED")
    public long modified;

    @Attribute("SOURCE_PROVIDER")
    public @Nullable String sourceProvider;

    @Attribute("RUNNER")
    public @Nullable String runner;

    @Attribute("COVERAGE_BY_TEST_ENABLED")
    public boolean coverageByTestEnabled;

    @Attribute("COVERAGE_TRACING_ENABLED")
    public boolean tracingEnabled;

    @Property(surroundWithTag = false)
    @AbstractCollection(surroundWithTag = false, elementTag = "FILTER", elementValueAttribute = "")
    public List<String> filters = new ArrayList<>();

    public Map<String, String> options = new LinkedHashMap<>();
}
