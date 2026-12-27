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
package consulo.language.codeStyle.internal.state;

import com.dslplatform.json.CompiledJson;
import com.dslplatform.json.JsonAttribute;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A code style scheme as it is saved. Values are texts by the name of their property, only the ones which are set are there, so
 * options of a plugin which is not installed are kept as they are.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@CompiledJson
public class CodeStyleSchemeState {
    @JsonAttribute(index = 10)
    public @Nullable String name;

    @JsonAttribute(index = 11)
    public @Nullable String parent;

    /**
     * Options which do not belong to a language.
     */
    @JsonAttribute(index = 12)
    public @Nullable Map<String, String> general;

    /**
     * Indents of the files without own ones.
     */
    @JsonAttribute(index = 13)
    public @Nullable Map<String, String> otherIndents;

    /**
     * Extension of the file type -> its indents.
     */
    @JsonAttribute(index = 14)
    public @Nullable Map<String, Map<String, String>> fileTypeIndents;

    /**
     * Id of the language -> its standard options, indents included.
     */
    @JsonAttribute(index = 15)
    public @Nullable Map<String, Map<String, String>> languages;

    /**
     * Id of the group -> its options.
     */
    @JsonAttribute(index = 16)
    public @Nullable Map<String, Map<String, String>> groups;

    /**
     * Id of the language -> xml of its arrangement rules.
     */
    @JsonAttribute(index = 17)
    public @Nullable Map<String, String> arrangements;

    /**
     * Everything with a structure of its own, as xml.
     */
    @JsonAttribute(index = 18)
    public @Nullable List<String> xml;

    public @Nullable Map<String, String> getLanguage(String languageId) {
        return languages == null ? null : languages.get(languageId);
    }

    public @Nullable Map<String, String> getGroup(String groupId) {
        return groups == null ? null : groups.get(groupId);
    }

    /**
     * Nothing is kept for an empty map.
     */
    public void setLanguage(String languageId, Map<String, String> texts) {
        languages = with(languages, languageId, texts);
    }

    public void setGroup(String groupId, Map<String, String> texts) {
        groups = with(groups, groupId, texts);
    }

    public void setArrangement(String languageId, String text) {
        Map<String, String> result = arrangements == null ? new TreeMap<>() : new TreeMap<>(arrangements);
        result.put(languageId, text);
        arrangements = result;
    }

    public void setFileTypeIndents(String extension, Map<String, String> texts) {
        fileTypeIndents = with(fileTypeIndents, extension, texts);
    }

    public void addXml(String text) {
        List<String> list = xml == null ? new ArrayList<>() : new ArrayList<>(xml);
        list.add(text);
        xml = list;
    }

    private static @Nullable Map<String, Map<String, String>> with(
        @Nullable Map<String, Map<String, String>> maps,
        String key,
        Map<String, String> texts
    ) {
        Map<String, Map<String, String>> result = maps == null ? new TreeMap<>() : new TreeMap<>(maps);
        if (texts.isEmpty()) {
            result.remove(key);
        }
        else {
            result.put(key, new TreeMap<>(texts));
        }
        return result.isEmpty() ? null : result;
    }

    /**
     * Takes over the settings of the other state, but not its name.
     */
    public void copySettingsFrom(CodeStyleSchemeState state) {
        general = state.general;
        otherIndents = state.otherIndents;
        fileTypeIndents = state.fileTypeIndents;
        languages = state.languages;
        groups = state.groups;
        arrangements = state.arrangements;
        xml = state.xml;
    }

    public boolean hasSameSettings(CodeStyleSchemeState state) {
        return Objects.equals(general, state.general)
            && Objects.equals(otherIndents, state.otherIndents)
            && Objects.equals(fileTypeIndents, state.fileTypeIndents)
            && Objects.equals(languages, state.languages)
            && Objects.equals(groups, state.groups)
            && Objects.equals(arrangements, state.arrangements)
            && Objects.equals(xml, state.xml);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof CodeStyleSchemeState that
            && getClass() == that.getClass()
            && Objects.equals(name, that.name)
            && Objects.equals(parent, that.parent)
            && hasSameSettings(that);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, parent, general, otherIndents, fileTypeIndents, languages, groups, arrangements, xml);
    }
}
