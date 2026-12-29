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
package consulo.it.setting;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.ui.setting.PerFileConfigurableBase;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.PerFileMappingsEx;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@ExtendWith(HeadlessProjectExtension.class)
public class PerFileConfigurableTest {
    private static class Mappings implements PerFileMappingsEx<String> {
        private final Map<VirtualFile, String> myMap = new HashMap<>();

        @Override
        public Map<VirtualFile, String> getMappings() {
            return myMap;
        }

        @Override
        public void setMappings(Map<VirtualFile, String> mappings) {
            Map<VirtualFile, String> copy = new HashMap<>(mappings);
            myMap.clear();
            myMap.putAll(copy);
        }

        @Override
        public void setMapping(@Nullable VirtualFile file, @Nullable String value) {
            if (value == null) {
                myMap.remove(file);
            }
            else {
                myMap.put(file, value);
            }
        }

        @Override
        public @Nullable String getMapping(@Nullable VirtualFile file) {
            return myMap.get(file);
        }

        @Override
        public @Nullable String getDefaultMapping(@Nullable VirtualFile file) {
            return "default";
        }

        @Override
        public @Nullable String getImmediateMapping(@Nullable VirtualFile file) {
            return myMap.get(file);
        }

        @Override
        public List<String> getAvailableValues() {
            return List.of("one", "two", "default");
        }
    }

    private static class Page extends PerFileConfigurableBase<String> {
        private Page(Project project, Mappings mappings) {
            super(project, mappings);
        }

        @Override
        protected LocalizeValue getValueText(String value) {
            return LocalizeValue.of(value);
        }

        @Override
        public String getId() {
            return "perFileTest";
        }

        @Override
        public LocalizeValue getDisplayName() {
            return LocalizeValue.of("Per File");
        }
    }

    private Disposable myUIDisposable;

    @BeforeEach
    public void setUp() {
        myUIDisposable = Disposable.newDisposable();
    }

    @AfterEach
    public void tearDown(CodeInsightTestFixture fixture) throws Exception {
        onUIThread(fixture, () -> {
            Disposer.dispose(myUIDisposable);
            return null;
        });
    }

    @Test
    public void openingAndApplyingChangesNothing(CodeInsightTestFixture fixture) throws Exception {
        VirtualFile file = fixture.addFileToProject("src/a/one.sand", "class A {}").getVirtualFile();
        Mappings mappings = new Mappings();
        mappings.myMap.put(null, "one");
        mappings.myMap.put(file.getParent(), "two");
        mappings.myMap.put(file, "gone value");
        Map<VirtualFile, String> before = new HashMap<>(mappings.myMap);

        onUIThread(fixture, () -> {
            Page page = open(fixture, mappings);
            assertThat(page.isModified()).isFalse();

            page.apply();
            assertThat(mappings.myMap).isEqualTo(before);

            page.disposeUIResources();
            assertThat(page.isModified()).isFalse();
            page.apply();
            assertThat(mappings.myMap).as("a closed page").isEqualTo(before);
            return null;
        });
    }

    @Test
    public void selectedFileIsAddedWithTheValueItHas(CodeInsightTestFixture fixture) throws Exception {
        VirtualFile file = fixture.addFileToProject("src/a/one.sand", "class A {}").getVirtualFile();
        VirtualFile other = fixture.addFileToProject("src/b/two.sand", "class B {}").getVirtualFile();
        Mappings mappings = new Mappings();
        mappings.myMap.put(file.getParent(), "two");

        onUIThread(fixture, () -> {
            Page page = open(fixture, mappings);

            page.selectFile(file);
            assertThat(page.isModified()).as("the directory above sets the value already").isFalse();

            page.selectFile(other);
            assertThat(page.isModified()).isTrue();
            page.apply();
            assertThat(mappings.myMap).containsOnly(Map.entry(file.getParent(), "two"), Map.entry(other, "default"));
            assertThat(page.isModified()).isFalse();
            return null;
        });
    }

    private Page open(CodeInsightTestFixture fixture, Mappings mappings) {
        Page page = new Page(fixture.getProject(), mappings);
        page.createUIComponent(myUIDisposable);
        page.reset();
        return page;
    }

    private static void onUIThread(CodeInsightTestFixture fixture, Callable<Void> action) throws Exception {
        fixture.getProject().getUIAccess().giveAsync(() -> {
            try {
                return action.call();
            }
            catch (Exception e) {
                throw new RuntimeException(e);
            }
        }).get(1, TimeUnit.MINUTES);
    }
}
