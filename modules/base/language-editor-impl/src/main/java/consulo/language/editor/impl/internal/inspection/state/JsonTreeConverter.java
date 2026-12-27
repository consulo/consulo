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
package consulo.language.editor.impl.internal.inspection.state;

import com.dslplatform.json.JsonConverter;
import com.dslplatform.json.JsonReader;
import com.dslplatform.json.JsonWriter;
import com.dslplatform.json.ObjectConverter;

/**
 * Lets a state have a value of any kind: {@code Map<String, Object>}, {@code List<Object>}, {@code String}, {@code Number},
 * {@code Boolean}. The options of an inspection are of a class only its plugin knows.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@JsonConverter(target = Object.class)
public abstract class JsonTreeConverter {
    public static final JsonReader.ReadObject<Object> JSON_READER = ObjectConverter::deserializeObject;
    public static final JsonWriter.WriteObject<Object> JSON_WRITER = JsonWriter::serializeObject;

    private JsonTreeConverter() {
    }
}
