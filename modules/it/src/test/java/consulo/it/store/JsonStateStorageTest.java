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
package consulo.it.store;

import consulo.component.internal.JsonStateComponent;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.RoamingType;
import consulo.component.store.impl.internal.storage.nio.PathFileBasedStorage;
import consulo.component.store.internal.StateStorage;
import consulo.component.store.internal.StreamProvider;
import consulo.disposer.Disposable;
import consulo.it.AllowLogError;
import consulo.it.HeadlessApplicationExtension;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class JsonStateStorageTest {
    private static final String NAME = "JsonOnly";
    private static final String OLD_XML = """
        <?xml version="1.0" encoding="UTF-8"?>
        <project version="4">
          <component name="JsonOnly" other="1">
            <option name="MARGIN" value="160" />
          </component>
        </project>
        """;

    /**
     * Is not supported by the xml serializer at all: the test fails if the state goes through it.
     */
    private static class JsonOnlyComponent implements JsonStateComponent<TestMapState> {
        TestMapState myState = new TestMapState();

        @Override
        public @Nullable TestMapState getState() {
            return myState;
        }

        @Override
        public void loadState(TestMapState state) {
            myState = state;
        }

        @Override
        public TestMapState readXmlState(Element element) {
            TestMapState state = new TestMapState();
            for (Element option : element.getChildren("option")) {
                state.options.put(option.getAttributeValue("name"), option.getAttributeValue("value"));
            }
            return state;
        }
    }

    private static class PlainBean {
        @SuppressWarnings("unused")
        public String text = "";
    }

    private static class PlainComponent implements PersistentStateComponent<Object> {
        @Override
        public @Nullable Object getState() {
            return null;
        }

        @Override
        public void loadState(Object state) {
        }
    }

    @TempDir
    private Path myDirectory;

    private Path myXmlFile;
    private Path myJsonFile;

    @BeforeEach
    public void setUp() {
        myXmlFile = myDirectory.resolve("settings.xml");
        myJsonFile = myDirectory.resolve("settings.json");
    }

    @Test
    public void oldXmlIsReadAndNotRewritten() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);

        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        assertThat(component.myState.options).containsOnly(Map.entry("MARGIN", "160"));

        assertThat(save(storage, component)).isFalse();
        assertThat(Files.readString(myXmlFile)).isEqualTo(OLD_XML);
        assertThat(myJsonFile).doesNotExist();
    }

    @Test
    public void changedStateReplacesXmlByJson() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);

        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        component.myState.options.put("MARGIN", "100");

        assertThat(save(storage, component)).isTrue();
        assertThat(myXmlFile).doesNotExist();
        assertThat(Files.readString(myJsonFile)).contains("\"MARGIN\": \"100\"");

        assertThat(save(storage, component)).as("nothing changed since").isFalse();
        assertThat(load(newStorage()).myState.options).containsEntry("MARGIN", "100");
    }

    @Test
    public void externalChangeOfJsonIsReported() throws IOException {
        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        component.myState.options.put("MARGIN", "100");
        save(storage, component);

        Files.writeString(myJsonFile, "{ \"JsonOnly\" : {\"options\":{\"MARGIN\":\"100\"}} }");
        assertThat(changed(storage)).as("only the formatting").isEmpty();

        Files.writeString(myJsonFile, Files.readString(myJsonFile).replace("100", "80"));
        assertThat(changed(storage)).containsExactly(NAME);
        assertThat(load(storage).myState.options).containsEntry("MARGIN", "80");

        Files.delete(myJsonFile);
        assertThat(changed(storage)).containsExactly(NAME);
    }

    @Test
    public void xmlReplacedByJsonOutsideIsReported() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);
        PathFileBasedStorage storage = newStorage();
        load(storage);

        Files.delete(myXmlFile);
        Files.writeString(myJsonFile, "{\"JsonOnly\":{\"options\":{\"MARGIN\":\"80\"}}}");
        assertThat(changed(storage)).containsExactly(NAME);
        assertThat(load(storage).myState.options).containsEntry("MARGIN", "80");
    }

    /**
     * The file of a component which has to be xml is not for a json only one, what is saved is not lost.
     */
    @Test
    @AllowLogError
    public void fileSharedWithXmlOnlyComponentIsNotTouched() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);
        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        component.myState.options.put("MARGIN", "100");
        PlainBean bean = new PlainBean();
        bean.text = "plain";

        StateStorage.ExternalizationSession session = storage.startExternalization();
        session.setState(component, NAME, component.getState(), null);
        session.setState(new PlainComponent(), "Plain", bean, null);
        session.createSaveSession(false).save(false);

        assertThat(Files.readString(myXmlFile)).isEqualTo(OLD_XML);
        assertThat(myJsonFile).doesNotExist();
    }

    @Test
    public void settingsSyncGetsJson() throws IOException {
        MemoryStreamProvider provider = new MemoryStreamProvider();
        PathFileBasedStorage storage = newStorage(provider);
        JsonOnlyComponent component = load(storage);
        component.myState.options.put("MARGIN", "100");
        save(storage, component);

        assertThat(new String(provider.myContents.get("settings"), StandardCharsets.UTF_8)).startsWith("{");
        assertThat(load(newStorage(provider)).myState.options).containsEntry("MARGIN", "100");
    }

    @Test
    public void xmlOfSettingsSyncIsRead() {
        MemoryStreamProvider provider = new MemoryStreamProvider();
        provider.myContents.put("settings", OLD_XML.getBytes(StandardCharsets.UTF_8));
        assertThat(load(newStorage(provider)).myState.options).containsEntry("MARGIN", "160");
    }

    @Test
    public void emptyStateIsRemoved() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);
        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        component.myState.options.clear();

        assertThat(save(storage, component)).isTrue();
        assertThat(myXmlFile).doesNotExist();
        assertThat(myJsonFile).doesNotExist();
    }

    @Test
    public void jsonFileWithoutAnyStateIsRemoved() throws IOException {
        Files.writeString(myJsonFile, "{\"JsonOnly\":{\"options\":{\"MARGIN\":\"80\"}}}");
        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);
        component.myState.options.clear();

        assertThat(save(storage, component)).isTrue();
        assertThat(myJsonFile).doesNotExist();
        assertThat(load(newStorage()).myState.options).isEmpty();
    }

    @Test
    public void stateIsRemovedFromDeprecatedStorage() throws IOException {
        Files.writeString(myXmlFile, OLD_XML);
        PathFileBasedStorage storage = newStorage();
        JsonOnlyComponent component = load(storage);

        StateStorage.ExternalizationSession session = storage.startExternalization();
        session.setState(component, NAME, new Element("empty"), null);
        session.createSaveSession(false).save(false);
        assertThat(myXmlFile).doesNotExist();
        assertThat(myJsonFile).doesNotExist();
    }

    /**
     * A component which did not change since the last save is not asked again.
     */
    @Test
    public void savedJsonIsNotReplacedByLoadedOne() throws IOException {
        Files.writeString(myJsonFile, "{\"A\":{\"limit\":1},\"B\":{\"limit\":1}}");
        PathFileBasedStorage storage = newStorage();
        storage.getState(null, "A", TestLimitState.class);
        storage.getState(null, "B", TestLimitState.class);

        saveLimit(storage, "A", 2);
        saveLimit(storage, "B", 2);

        PathFileBasedStorage loaded = newStorage();
        assertThat(loaded.getState(null, "A", TestLimitState.class).limit).isEqualTo(2);
        assertThat(loaded.getState(null, "B", TestLimitState.class).limit).isEqualTo(2);
    }

    @Test
    public void stateSetBackToDefaultIsRemovedFromJson() throws IOException {
        Files.writeString(myJsonFile, "{\"A\":{\"limit\":1},\"B\":{\"limit\":1}}");
        PathFileBasedStorage storage = newStorage();
        storage.getState(null, "A", TestLimitState.class);

        saveLimit(storage, "A", new TestLimitState().limit);

        assertThat(Files.readString(myJsonFile)).doesNotContain("\"A\"").contains("\"B\"");
    }

    private static class MemoryStreamProvider extends StreamProvider {
        private final Map<String, byte[]> myContents = new HashMap<>();

        @Override
        public void saveContent(String fileSpec, byte[] content, RoamingType roamingType) {
            myContents.put(fileSpec, content);
        }

        @Override
        public @Nullable InputStream loadContent(String fileSpec, RoamingType roamingType) {
            byte[] content = myContents.get(fileSpec);
            return content == null ? null : new ByteArrayInputStream(content);
        }

        @Override
        public Collection<String> listSubFiles(String fileSpec, RoamingType roamingType) {
            return myContents.keySet();
        }

        @Override
        public void delete(String fileSpec, RoamingType roamingType) {
            myContents.remove(fileSpec);
        }
    }

    private PathFileBasedStorage newStorage() {
        return newStorage(null);
    }

    private PathFileBasedStorage newStorage(@Nullable StreamProvider streamProvider) {
        return new PathFileBasedStorage(
            myDirectory.resolve("settings"),
            "settings",
            RoamingType.DEFAULT,
            null,
            "project",
            Disposable.newDisposable(),
            null,
            streamProvider,
            true,
            false,
            null
        );
    }

    private static JsonOnlyComponent load(PathFileBasedStorage storage) {
        JsonOnlyComponent component = new JsonOnlyComponent();
        TestMapState state = storage.getState(component, NAME, TestMapState.class);
        if (state != null) {
            component.loadState(state);
        }
        return component;
    }

    private static boolean save(PathFileBasedStorage storage, JsonOnlyComponent component) {
        StateStorage.ExternalizationSession session = storage.startExternalization();
        session.setState(component, NAME, component.getState(), null);
        StateStorage.SaveSession saveSession = session.createSaveSession(false);
        if (saveSession == null) {
            return false;
        }
        saveSession.save(false);
        return true;
    }

    private static void saveLimit(PathFileBasedStorage storage, String name, int limit) {
        TestLimitState state = new TestLimitState();
        state.limit = limit;
        StateStorage.ExternalizationSession session = storage.startExternalization();
        session.setState(new PlainComponent(), name, state, null);
        session.createSaveSession(false).save(false);
    }

    private static Set<String> changed(PathFileBasedStorage storage) {
        Set<String> result = new HashSet<>();
        storage.analyzeExternalChangesAndUpdateIfNeed(result);
        return result;
    }
}
