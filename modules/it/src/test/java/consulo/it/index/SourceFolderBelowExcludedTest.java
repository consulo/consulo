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
package consulo.it.index;

import consulo.application.WriteAction;
import consulo.content.base.ExcludedContentFolderTypeProvider;
import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.language.content.ProductionContentFolderTypeProvider;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.ContentEntry;
import consulo.module.content.layer.ModifiableRootModel;
import consulo.project.Project;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.file.Files;
import java.nio.file.Path;

import static consulo.it.index.ScanningTestSupport.awaitIdle;
import static consulo.it.index.ScanningTestSupport.findClasses;
import static consulo.it.index.ScanningTestSupport.findFile;
import static consulo.it.index.ScanningTestSupport.waitFor;

/**
 * A build generates sources below its output directory, which is excluded. The first build creates the whole tree, so all the
 * file system tells is that the excluded directory was created.
 */
@ExtendWith(HeadlessProjectExtension.class)
public class SourceFolderBelowExcludedTest {
    @Test
    public void folderCreatedAfterItBecameSource(HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-generated");
        Project project = open(projects, directory);

        addFolders(project, directory);
        awaitIdle(project);
        generate(directory);
        findFile(directory).refresh(false, true);

        waitFor("the generated class is indexed", () -> !findClasses(project, "Generated").isEmpty());
    }

    @Test
    public void folderBecomesSourceBeforeTheFileSystemKnowsIt(HeadlessProjects projects) throws Exception {
        Path directory = Files.createTempDirectory("consulo-it-generated");
        Project project = open(projects, directory);

        generate(directory);
        addFolders(project, directory);
        findFile(directory).refresh(false, true);

        waitFor("the generated class is indexed", () -> !findClasses(project, "Generated").isEmpty());
    }

    private static Project open(HeadlessProjects projects, Path directory) throws Exception {
        ScanningTestSupport.createSandFiles(directory, 1, "Foo");
        Project project = projects.open(directory);
        ScanningTestSupport.addContentRoot(project, directory);
        awaitIdle(project);
        waitFor("the project is indexed", () -> !findClasses(project, "Foo0").isEmpty());
        return project;
    }

    private static void generate(Path directory) throws Exception {
        Path generated = directory.resolve("target/generated-sources/some/pack");
        Files.createDirectories(generated);
        Files.writeString(generated.resolve("generated.sand"), "class Generated {}");
    }

    private static void addFolders(Project project, Path directory) {
        Module module = ModuleManager.getInstance(project).getModules()[0];
        String target = VirtualFileUtil.pathToUrl(directory.resolve("target").toString());
        WriteAction.run(() -> {
            ModifiableRootModel rootModel = ModuleRootManager.getInstance(module).getModifiableModel();
            ContentEntry contentEntry = rootModel.getContentEntries()[0];
            contentEntry.addFolder(target, ExcludedContentFolderTypeProvider.getInstance());
            contentEntry.addFolder(target + "/generated-sources", ProductionContentFolderTypeProvider.getInstance());
            rootModel.commit();
        });
    }
}
