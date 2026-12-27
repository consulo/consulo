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
package consulo.it.inspection;

import consulo.application.Application;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.persist.RoamingType;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.component.persist.scheme.SchemeProcessor;
import consulo.component.store.impl.internal.scheme.SchemeManagerImpl;
import consulo.it.AllowLogError;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.inspection.InspectionProfileManagerImpl;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManagerImpl;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.inspection.scheme.ToolsImpl;
import consulo.language.editor.impl.internal.inspection.state.InspectionProfileState;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.rawHighlight.HighlightInfoTypeImpl;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.inspection.SandLocalInspection;
import consulo.sandboxPlugin.lang.inspection.SandLocalInspectionState;
import consulo.ui.color.RGBColor;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.internal.VirtualFileTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The files of inspection profiles, in projects and of the application, the ones older versions wrote too.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class InspectionProfileStorageTest {
    private static final String TOOL = new SandLocalInspection().getShortName();

    private static final String OLD_PROFILE = """
        <component name="InspectionProjectProfileManager">
          <profile version="1.0">
            <option name="myName" value="Mine" />
            <description>What we agreed on</description>
            <inspection_tool class="OfPluginWhichIsNotInstalled" enabled="false" level="ERROR" enabled_by_default="false">
              <scope name="Tests" level="WARNING" enabled="true">
                <option name="ignored" value="c" />
              </scope>
              <option name="ignored" value="a,b" />
            </inspection_tool>
            <inspection_tool class="%s" enabled="true" level="WARNING" enabled_by_default="false">
              <scope name="Tests" level="ERROR" enabled="true" />
              <option name="checkClass" value="true" />
              <option name="someString" value="text" />
            </inspection_tool>
          </profile>
        </component>""".formatted(TOOL);

    private static final String OLD_SETTINGS = """
        <component name="InspectionProjectProfileManager">
          <settings>
            <info color="ff00ff">
              <option name="FOREGROUND" value="ff" />
              <option name="FONT_TYPE" value="1" />
              <option name="myName" value="Ours" />
              <option name="myVal" value="350" />
              <option name="myExternalName" value="Ours" />
            </info>
            <option name="PROJECT_PROFILE" value="Mine" />
            <option name="USE_PROJECT_PROFILE" value="true" />
            <version value="1.0" />
          </settings>
        </component>""";

    @Test
    public void oldFilesAreReadAndStay(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS));
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);

        InspectionProfileImpl profile = manager.getCurrentProfile();
        assertThat(profile.getName()).isEqualTo("Mine");
        assertThat(profile.isProjectLevel()).isTrue();
        assertThat(profile.getDescription()).isEqualTo("What we agreed on");
        checkTool(profile, project);
        HighlightSeverity severity = manager.getOwnSeverityRegistrar().getSeverity("Ours");
        assertThat(severity.myVal).isEqualTo(350);
        TextAttributes attributes = manager.getOwnSeverityRegistrar().getTextAttributesBySeverity(severity);
        assertThat(attributes.getForegroundColor()).isEqualTo(RGBColor.fromRGBValue(0xff));
        assertThat(attributes.getFontType()).isEqualTo(1);

        save(project, application);
        assertThat(read(directory)).isEqualTo(new TreeMap<>(Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS)));
    }

    @Test
    public void changedProfileReplacesItsOldFile(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS));
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        checkTool(profile, project);
        profile.modifyProfile(model -> ((InspectionProfileImpl) model).setDescription("Another one"));
        checkTool(profile, project);
        save(project, application);

        Map<String, String> files = read(directory);
        assertThat(files.keySet()).containsExactly("Mine.json", "profiles_settings.xml");
        assertThat(withoutSpaces(files.get("Mine.json"))).as("of a plugin which is here: values of its class")
            .contains("\"options\":{\"checkClass\":true,\"someString\":\"text\"}");
        assertThat(files.get("Mine.json"))
            .contains("\"description\": \"Another one\"")
            // the plugin which knows it is not here
            .contains("OfPluginWhichIsNotInstalled").contains("value=\\\"a,b\\\"");

        Project again = projects.open(directory);
        InspectionProfileImpl readProfile = InspectionProjectProfileManagerImpl.getInstanceImpl(again).getCurrentProfile();
        assertThat(readProfile.getDescription()).isEqualTo("Another one");
        checkTool(readProfile, again);
        save(again, application);
        assertThat(read(directory)).isEqualTo(files);
    }

    /**
     * An option of an inspection which is not installed is the same after the profile was read and written with JSON only.
     */
    @Test
    public void jsonOfUnknownInspectionIsKept(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.json", """
            {"tools": {"Unknown": {"options": {"a": [1, 2.50, {"b": null}], "c": false}, "enabled": true, "level": "Theirs"}}, "name": "Mine"}
            """));
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        manager.setProjectProfile("Mine");
        manager.getCurrentProfile().modifyProfile(model -> model.enableTool(TOOL, null, project));
        manager.getCurrentProfile().setDescription("Changed");
        save(project, application);

        assertThat(withoutSpaces(read(directory).get("Mine.json")))
            .contains("\"Unknown\":{\"enabled\":true,\"level\":\"Theirs\",\"options\":{\"a\":[1,2.50,{\"b\":null}],\"c\":false}}");
    }

    @Test
    public void choiceOfTheProject(Application application, HeadlessProjects projects) throws Exception {
        Path directory = projects.newDirectory();
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        assertThat(manager.getInspectionProfile().getName()).isEqualTo("Project Default");
        save(project, application);
        assertThat(read(directory)).as("nothing is chosen").isEmpty();

        // was lost before, when no profile of the project had anything in it
        manager.setProjectProfile(null);
        save(project, application);
        assertThat(read(directory)).containsOnlyKeys("profiles_settings.json");

        InspectionProjectProfileManagerImpl again = InspectionProjectProfileManagerImpl.getInstanceImpl(projects.open(directory));
        assertThat(again.getProjectProfile()).isNull();
        assertThat(again.getInspectionProfile()).isSameAs(InspectionProfileManager.getInstance().getRootProfile());
    }

    /**
     * Somebody who shares the project has a newer version: the old file is gone, there is a new one.
     */
    @Test
    public void otherFilesAfterAnUpdateOfTheProject(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS));
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        assertThat(manager.getCurrentProfile().getDescription()).isEqualTo("What we agreed on");
        Path folder = folder(directory);
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(folder).getChildren();

        Files.delete(folder.resolve("Mine.xml"));
        Files.writeString(folder.resolve("Mine.json"), "{\"name\": \"Mine\", \"description\": \"From somebody else\"}");
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(folder).refresh(false, true);
        waitFor(() -> "From somebody else".equals(manager.getCurrentProfile().getDescription()));

        save(project, application);
        assertThat(read(directory)).containsOnlyKeys("Mine.json", "profiles_settings.xml");
        assertThat(read(directory).get("Mine.json")).contains("From somebody else");
    }

    @Test
    public void lockedProfileHasAllInspections(Application application, HeadlessProjects projects) throws Exception {
        Path directory = projects.newDirectory();
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        InspectionProfileImpl profile = manager.getCurrentProfile();
        profile.initInspectionTools(project);
        profile.lockProfile(true);
        save(project, application);
        assertThat(read(directory).get("Project_Default.json")).contains("\"locked\": true").contains(TOOL);

        Project again = projects.open(directory);
        InspectionProfileImpl readProfile = InspectionProjectProfileManagerImpl.getInstanceImpl(again).getCurrentProfile();
        assertThat(readProfile.isProfileLocked()).isTrue();
        assertThat(readProfile.getTools(TOOL, again).isEnabled()).isEqualTo(profile.getTools(TOOL, project).isEnabled());
    }

    /**
     * A copy has the settings of its source, and none of them in common with it.
     */
    @Test
    public void copyOfAProfile(HeadlessProjects projects) throws Exception {
        Project project = projects.open(newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS)));
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        InspectionProfileImpl model = (InspectionProfileImpl) profile.getModifiableModel();
        checkTool(model, project);
        options(model, project).setSomeString("changed in the copy");
        assertThat(options(profile, project).getSomeString()).isEqualTo("text");
        assertThat(model.writeState().tools).containsOnlyKeys("OfPluginWhichIsNotInstalled", TOOL);

        model.commit();
        assertThat(options(profile, project).getSomeString()).isEqualTo("changed in the copy");
        assertThat(profile.writeState().tools.get("OfPluginWhichIsNotInstalled").xml).contains("a,b");
    }

    /**
     * What was changed and set back again is a change of the file which was written in between.
     */
    @Test
    public void changeIsUndone(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS));
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        InspectionProfileImpl profile = manager.getCurrentProfile();
        checkTool(profile, project);

        profile.modifyProfile(model -> options((InspectionProfileImpl) model, project).setSomeString("other"));
        manager.setProjectProfile(null);
        save(project, application);
        assertThat(read(directory)).containsOnlyKeys("Mine.json", "profiles_settings.json");
        assertThat(read(directory).get("Mine.json")).contains("\"other\"");

        profile.modifyProfile(model -> options((InspectionProfileImpl) model, project).setSomeString("text"));
        manager.setProjectProfile("Mine");
        save(project, application);
        assertThat(read(directory).get("Mine.json")).doesNotContain("\"other\"");

        Project again = projects.open(directory);
        InspectionProfileImpl readProfile = InspectionProjectProfileManagerImpl.getInstanceImpl(again).getCurrentProfile();
        assertThat(readProfile.getName()).isEqualTo("Mine");
        checkTool(readProfile, again);
    }

    @Test
    public void settingsSurviveAnUpdateOfThePlugin(HeadlessProjects projects) throws Exception {
        Project project = projects.open(newProject(projects, Map.of("Mine.xml", OLD_PROFILE, "profiles_settings.xml", OLD_SETTINGS)));
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        InspectionProfileState read = profile.writeState();

        // not changed: the plugin comes back to what is in the file
        reloadPlugin(profile, project);
        assertThat(profile.writeState()).isSameAs(read);

        profile.modifyProfile(model -> options((InspectionProfileImpl) model, project).setSomeString("other"));
        InspectionProfileState changed = profile.writeState();
        profile.removePluginTools(SandLocalInspection.class.getClassLoader());
        assertThat(profile.writeState()).isEqualTo(changed);
        profile.addPluginTools(project);
        assertThat(options(profile, project).getSomeString()).isEqualTo("other");
        assertThat(profile.writeState()).isEqualTo(changed);

        // as in the base profile: not in the file any more, though it was there when the profile was read
        profile.modifyProfile(model -> {
            ToolsImpl tools = ((InspectionProfileImpl) model).getTools(TOOL, project);
            ToolsImpl base = profile.getBaseProfile().getTools(TOOL, project);
            tools.removeAllScopes();
            tools.setDefaultState(base.getTool().createCopy(), base.getDefaultState().isEnabled(), base.getDefaultState().getLevel());
            tools.setEnabled(base.isEnabled());
        });
        assertThat(profile.writeState().tools).containsOnlyKeys("OfPluginWhichIsNotInstalled");
        profile.removePluginTools(SandLocalInspection.class.getClassLoader());
        assertThat(profile.writeState().tools).containsOnlyKeys("OfPluginWhichIsNotInstalled");
    }

    private static void reloadPlugin(InspectionProfileImpl profile, Project project) {
        profile.removePluginTools(SandLocalInspection.class.getClassLoader());
        profile.addPluginTools(project);
    }

    @Test
    public void levelOfUnknownSeverityIsKept(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("Mine.json", """
            {"name": "Mine", "tools": {"%s": {"enabled": true, "level": "Theirs"}}}
            """.formatted(TOOL), "profiles_settings.json", "{\"profile\": \"Mine\"}"));
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        assertThat(profile.getTools(TOOL, project).getLevel()).isEqualTo(HighlightDisplayLevel.WARNING);
        profile.setDescription("Changed");
        save(project, application);
        assertThat(withoutSpaces(read(directory).get("Mine.json"))).contains("Changed").contains("\"level\":\"Theirs\"");
    }

    /**
     * Nobody may lose what is in a file only because it cannot be read here and now.
     */
    @Test
    @AllowLogError
    public void brokenFilesStay(Application application, HeadlessProjects projects) throws Exception {
        Map<String, String> files = new TreeMap<>(Map.of(
            "Project_Default.json", "<<<<<<< HEAD {\"name\": \"Project Default\"}",
            "Other.json", "{\"name\": \"Other\", \"tools\": []}",
            "Old.xml", "<component name=\"InspectionProjectProfileManager\"><<<<<<< HEAD"
        ));
        Path directory = newProject(projects, files);
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        save(project, application);
        assertThat(read(directory)).isEqualTo(files);

        profile.setDescription("Changed");
        save(project, application);
        Map<String, String> saved = read(directory);
        assertThat(saved.remove("Project_Default2.json")).contains("Changed");
        assertThat(saved).isEqualTo(files);
        assertThat(InspectionProjectProfileManagerImpl.getInstanceImpl(projects.open(directory)).getCurrentProfile().getDescription())
            .isEqualTo("Changed");
    }

    @Test
    public void newFileCountsWhenBothAreThere(Application application, HeadlessProjects projects) throws Exception {
        String json = "{\"name\": \"Mine\", \"description\": \"The new one\"}";
        Map<String, String> files = new TreeMap<>(Map.of("Mine.xml", OLD_PROFILE, "Mine.json", json, "profiles_settings.xml", OLD_SETTINGS));
        Path directory = newProject(projects, files);
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        assertThat(profile.getDescription()).isEqualTo("The new one");
        save(project, application);
        assertThat(read(directory)).isEqualTo(files);

        profile.setDescription("Changed");
        save(project, application);
        assertThat(read(directory)).containsOnlyKeys("Mine.json", "profiles_settings.xml");
    }

    /**
     * Somebody forgot to share the profile: the choice of the project is not touched.
     */
    @Test
    public void chosenProfileIsMissing(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("profiles_settings.xml", OLD_SETTINGS));
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        assertThat(profile.getName()).isEqualTo("Project Default");
        profile.initInspectionTools(project);
        save(project, application);
        assertThat(read(directory)).isEqualTo(Map.of("profiles_settings.xml", OLD_SETTINGS));
    }

    /**
     * The profile of the project was made of the one of the application, then the user added another one.
     */
    @Test
    public void defaultProfileBesideAnotherOne(Application application, HeadlessProjects projects) throws Exception {
        Path directory = projects.newDirectory();
        Project project = projects.open(directory);
        InspectionProjectProfileManagerImpl manager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        InspectionProfileImpl mine = new InspectionProfileImpl(manager.getCurrentProfile());
        mine.setName("Mine");
        manager.updateProfile(mine);
        save(project, application);
        assertThat(read(directory)).containsOnlyKeys("Mine.json", "Project_Default.json");
        assertThat(InspectionProjectProfileManagerImpl.getInstanceImpl(projects.open(directory)).getCurrentProfile().getName())
            .isEqualTo("Project Default");
    }

    /**
     * A severity somebody else needs is added, the order of the others is not touched.
     */
    @Test
    public void orderOfSeverities(Application application, HeadlessProjects projects) throws Exception {
        Path directory = newProject(projects, Map.of("profiles_settings.json", """
            {
              "severities": [{"name": "Beta", "value": 310}, {"name": "Alpha", "value": 320}],
              "severityOrder": ["INFORMATION", "Beta", "WARNING", "Alpha", "ERROR"]
            }
            """));
        Map<String, String> files = read(directory);
        Project project = projects.open(directory);
        save(project, application);
        assertThat(read(directory)).isEqualTo(files);

        SeverityRegistrarImpl registrar = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getOwnSeverityRegistrar();
        HighlightSeverity alpha = registrar.getSeverity("Alpha");
        assertThat(registrar.compare(registrar.getSeverity("Beta"), HighlightSeverity.WARNING)).isNegative();
        HighlightSeverity gamma = new HighlightSeverity("Gamma", 330);
        registrar.registerSeverity(
            new SeverityRegistrarImpl.SeverityBasedTextAttributes(
                new TextAttributes(),
                new HighlightInfoTypeImpl(gamma, TextAttributesKey.find("Gamma"))
            ),
            null
        );
        assertThat(registrar.compare(registrar.getSeverity("Beta"), HighlightSeverity.WARNING)).as("still the order of the user").isNegative();
        assertThat(registrar.compare(alpha, HighlightSeverity.WARNING)).isPositive();
        assertThat(registrar.compare(gamma, HighlightSeverity.ERROR)).isNegative();
        save(project, application);

        files = read(directory);
        save(projects.open(directory), application);
        assertThat(read(directory)).isEqualTo(files);
    }

    @Test
    public void pathsOfTheProjectAreNotAbsolute(Application application, HeadlessProjects projects) throws Exception {
        // has to be escaped in xml
        Path directory = projects.newDirectory().resolve("R&D");
        write(directory, Map.of(
            "Mine.xml", OLD_PROFILE.replace("a,b", "$PROJECT_DIR$/a").replace("\"text\"", "\"$PROJECT_DIR$/b\""),
            "profiles_settings.xml", OLD_SETTINGS
        ));
        Project project = projects.open(directory);
        InspectionProfileImpl profile = InspectionProjectProfileManagerImpl.getInstanceImpl(project).getCurrentProfile();
        assertThat(options(profile, project).getSomeString()).endsWith("/b").doesNotContain("$");
        profile.setDescription("Changed");
        save(project, application);
        assertThat(read(directory).get("Mine.json")).contains("$PROJECT_DIR$/a").contains("$PROJECT_DIR$/b");

        Project again = projects.open(directory);
        InspectionProfileImpl readProfile = InspectionProjectProfileManagerImpl.getInstanceImpl(again).getCurrentProfile();
        assertThat(options(readProfile, again).getSomeString()).endsWith("R&D/b");
        assertThat(readProfile.writeState().tools.get("OfPluginWhichIsNotInstalled").xml).contains("R&amp;D/a");
    }

    @Test
    public void profilesOfTheApplication(Application application, InspectionCacheService cache, @TempDir Path directory) throws Exception {
        String old = OLD_PROFILE.replace("<component name=\"InspectionProjectProfileManager\">", "").replace("</component>", "")
            .replace("<profile version", "<inspections profile_name=\"Mine\" version").replace("</profile>", "</inspections>").strip();
        Path oldFile = directory.resolve("Mine.xml");
        Files.writeString(oldFile, old);

        InspectionProfileManagerImpl manager = newApplicationManager(application, cache, directory);
        InspectionProfileImpl profile = (InspectionProfileImpl) manager.getProfile("Mine", false);
        checkTool(profile, null);
        manager.getSchemeManager().save();
        assertThat(oldFile).as("used, not changed").hasContent(old);

        profile.setDescription("Another one");
        manager.getSchemeManager().save();
        assertThat(oldFile).doesNotExist();
        InspectionProfile again = newApplicationManager(application, cache, directory).getProfile("Mine", false);
        assertThat(((InspectionProfileImpl) again).getDescription()).isEqualTo("Another one");
        checkTool((InspectionProfileImpl) again, null);
    }

    private static InspectionProfileManagerImpl newApplicationManager(Application application, InspectionCacheService cache, Path directory) {
        VirtualFileTracker tracker = application.getInstance(VirtualFileTracker.class);
        InspectionProfileManagerImpl manager = new InspectionProfileManagerImpl(application, cache, new SchemeManagerFactory() {
            @Override
            public <T, E extends ExternalizableScheme> SchemeManager<T, E> createSchemeManager(
                String fileSpec,
                SchemeProcessor<T, E> processor,
                RoamingType roamingType
            ) {
                return new SchemeManagerImpl<>(fileSpec, tracker, processor, roamingType, null, directory.toFile());
            }

            @Override
            public void updateConfigFilesFromStreamProviders() {
            }
        });
        manager.afterLoad(true);
        return manager;
    }

    private static void checkTool(InspectionProfileImpl profile, Project project) {
        ToolsImpl tools = profile.getTools(TOOL, project);
        assertThat(tools.isEnabled()).isTrue();
        assertThat(tools.getDefaultState().isEnabled()).as("only on in the scope").isFalse();
        assertThat(tools.getDefaultState().getLevel()).isEqualTo(HighlightDisplayLevel.WARNING);
        assertThat(tools.getNonDefaultTools()).singleElement().satisfies(scope -> {
            assertThat(scope.getScopeId()).isEqualTo("Tests");
            assertThat(scope.isEnabled()).isTrue();
            assertThat(scope.getLevel()).isEqualTo(HighlightDisplayLevel.ERROR);
            assertThat(((SandLocalInspectionState) scope.getTool().getState()).isCheckClass()).isFalse();
        });
        assertThat(options(profile, project).isCheckClass()).isTrue();
        assertThat(options(profile, project).getSomeString()).isEqualTo("text");
    }

    private static SandLocalInspectionState options(InspectionProfileImpl profile, Project project) {
        return (SandLocalInspectionState) profile.getTools(TOOL, project).getDefaultState().getTool().getState();
    }

    private static String withoutSpaces(String text) {
        return text.replaceAll("\\s", "");
    }

    private static Path newProject(HeadlessProjects projects, Map<String, String> files) throws IOException {
        Path directory = projects.newDirectory();
        write(directory, files);
        return directory;
    }

    private static void write(Path directory, Map<String, String> files) throws IOException {
        Files.createDirectories(folder(directory));
        for (Map.Entry<String, String> file : files.entrySet()) {
            Files.writeString(folder(directory).resolve(file.getKey()), file.getValue());
        }
    }

    private static Path folder(Path directory) {
        return directory.resolve(Project.DIRECTORY_STORE_FOLDER).resolve("inspectionProfiles");
    }

    private static Map<String, String> read(Path directory) throws IOException {
        Map<String, String> result = new TreeMap<>();
        if (Files.exists(folder(directory))) {
            try (Stream<Path> files = Files.list(folder(directory))) {
                for (Path file : files.toList()) {
                    result.put(file.getFileName().toString(), Files.readString(file));
                }
            }
        }
        return result;
    }

    private static void save(Project project, Application application) throws Exception {
        project.saveAsync(application.getLastUIAccess())
            .runAsync(CoroutineScope.of(project.coroutineContext()), null)
            .toFuture()
            .get(HeadlessProjects.TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("the profile is read again").isLessThan(deadline);
            Thread.sleep(50);
        }
    }
}
