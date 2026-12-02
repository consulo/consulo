/*
 * Copyright 2013-2017 consulo.io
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
package consulo.module.creation.impl.internal.importing;

import consulo.module.creation.impl.localize.ModuleCreationImplLocalize;
import consulo.application.Application;
import consulo.module.creation.NewOrImportModuleUtil;
import consulo.module.creation.importing.ModuleImportContext;
import consulo.module.creation.importing.ModuleImportProvider;
import consulo.project.Project;
import consulo.project.ProjectOpenContext;
import consulo.project.localize.ProjectLocalize;
import consulo.project.impl.internal.DefaultProjectOpenProcessor;
import consulo.project.internal.ProjectOpenProcessor;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.UIAccess;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineStep;
import consulo.util.concurrent.coroutine.step.CallSubroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import consulo.util.concurrent.coroutine.step.Condition;
import consulo.util.dataholder.Key;
import consulo.util.io.FileUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.ThreeState;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 31-Jan-17
 */
// a null file is how the steps tell the last one that the import was cancelled, and the coroutine steps take no nullable values
@SuppressWarnings("NullAway")
public class ImportProjectOpenProcessor extends ProjectOpenProcessor {
    private static final Key<ImportTarget> IMPORT_TARGET = Key.create("ImportProjectOpenProcessor.target");

    private final Application myApplication;

    public ImportProjectOpenProcessor(Application application) {
        myApplication = application;
    }

    @Override
    public @Nullable Image getIcon(Path file) {
        return myApplication.getExtensionPoint(ModuleImportProvider.class).computeSafeIfAny((p) -> p.canImport(file) ? p.getIcon() : null);
    }

    @Override
    public boolean canOpenProject(Path file) {
        return myApplication.getExtensionPoint(ModuleImportProvider.class).findFirstSafe((p) -> p.canImport(file)) != null;
    }

    @Override
    public <I> Coroutine<I, VirtualFile> prepareSteps(UIAccess uiAccess,
                                                      ProjectOpenContext openContext,
                                                      Coroutine<I, VirtualFile> in) {
        boolean interactive = !Boolean.TRUE.equals(openContext.getUserData(ProjectOpenContext.NON_INTERACTIVE));
        return in
            // Build import request (available providers + expected project path)
            .then(CodeExecution.<VirtualFile, ImportRequest>apply(o -> createRequest(o.toNioPath())))
            // Ask "open existing or reimport?" when an existing project is present
            .then(askOpenOrReimport(uiAccess, interactive))
            // Reimport -> run import wizard, or - nobody to ask - open the directory as it is: what finds unlinked builds
            // links its build once it is open; open existing -> reuse resolved directory
            .then(Condition.doIfElse(
                ImportRequest::needsImport,
                interactive ? runImport(uiAccess) : openAsIs(),
                CodeExecution.<ImportRequest, VirtualFile>apply(request -> request.openExistingDir)))
            // Cancel check (null means user cancelled)
            .then(CodeExecution.<VirtualFile, VirtualFile>apply((virtualFile, continuation) -> {
                if (virtualFile == null) {
                    continuation.cancel();
                    return null;
                }
                return virtualFile;
            }));
    }

    private ImportRequest createRequest(Path fileOrDir) {
        List<ModuleImportProvider> providers =
            myApplication.getExtensionPoint(ModuleImportProvider.class).collectFiltered(p -> p.canImport(fileOrDir));

        if (providers.isEmpty()) {
            throw new IllegalArgumentException("must be not empty");
        }

        String expectedProjectPath = ModuleImportProvider.getDefaultPath(fileOrDir);
        return new ImportRequest(fileOrDir, providers, expectedProjectPath);
    }

    private CoroutineStep<ImportRequest, ImportRequest> askOpenOrReimport(UIAccess uiAccess, boolean interactive) {
        return CompletableFutureStep.await(request -> {
            if (!DefaultProjectOpenProcessor.getInstance().canOpenProject(Path.of(request.expectedProjectPath))) {
                return CompletableFuture.completedFuture(request);
            }

            if (!interactive) {
                // what is there already is kept - a reimport throws away what was set up in it
                request.openExistingDir = LocalFileSystem.getInstance().refreshAndFindFileByPath(request.expectedProjectPath);
                return CompletableFuture.completedFuture(request);
            }

            CompletableFuture<ImportRequest> future = new CompletableFuture<>();
            uiAccess.give(() -> createReimportAlert(request).showAsync().whenComplete((threeState, error) -> {
                if (error != null) {
                    return;
                }

                switch (threeState) {
                    case YES:
                        // Open existing project — resolve VirtualFile for the project directory
                        request.openExistingDir = LocalFileSystem.getInstance().refreshAndFindFileByPath(request.expectedProjectPath);
                        break;
                    case NO:
                        // Reimport — leave openExistingDir null so needsImport() is true
                        break;
                    case UNSURE:
                        request.cancelled = true;
                        break;
                }
                future.complete(request);
            }));
            return future;
        });
    }

    private MessageBoxBuilder<ThreeState> createReimportAlert(ImportRequest request) {
        MessageBoxBuilder<ThreeState> alert = MessageBoxBuilder.create();
        alert.title(ProjectLocalize.titleOpenProject());
        alert.text(ModuleCreationImplLocalize.projectImportOpenExisting(
            "an existing project",
            FileUtil.toSystemDependentName(request.file.toString()),
            request.file.getFileName().toString()
        ));
        alert.asQuestion();

        alert.button(MessageButtonRole.YES, ModuleCreationImplLocalize.projectImportOpenExistingOpenexisting(), ThreeState.YES);
        alert.asDefaultButton();

        alert.button(MessageButtonRole.NO, ModuleCreationImplLocalize.projectImportOpenExistingReimport(), ThreeState.NO);

        alert.button(MessageButtonRole.CANCEL, ThreeState.UNSURE);
        alert.asExitButton();
        return alert;
    }

    private static CoroutineStep<ImportRequest, VirtualFile> openAsIs() {
        return CodeExecution.<ImportRequest, VirtualFile>apply(
            request -> LocalFileSystem.getInstance().refreshAndFindFileByPath(request.expectedProjectPath)
        );
    }

    private CoroutineStep<ImportRequest, VirtualFile> runImport(UIAccess uiAccess) {
        return CallSubroutine.<ImportRequest, VirtualFile>call(continuation -> importCoroutine(uiAccess));
    }

    private Coroutine<ImportRequest, VirtualFile> importCoroutine(UIAccess uiAccess) {
        return Coroutine.<ImportRequest, ImportTarget>first(
                CompletableFutureStep.await(request -> showImportChooser(request, uiAccess)))
            // Stash the chosen target for the import subroutine
            .then(CodeExecution.<ImportTarget, ImportTarget>apply((target, continuation) -> {
                if (target != null) {
                    continuation.putCopyableUserData(IMPORT_TARGET, target);
                }
                return target;
            }))
            // A target was chosen -> import; otherwise cancelled -> null
            .then(Condition.doIfElse(
                target -> target != null,
                importProjectStep(uiAccess),
                CodeExecution.<ImportTarget, VirtualFile>apply(target -> null)));
    }

    private CompletableFuture<ImportTarget> showImportChooser(ImportRequest request, UIAccess uiAccess) {
        CompletableFuture<ImportTarget> future = new CompletableFuture<>();
        uiAccess.give(() -> {
            CompletableFuture<Pair<ModuleImportContext, ModuleImportProvider<ModuleImportContext>>> result = new CompletableFuture<>();
            ModuleImportProcessor.showImportChooser(null, request.file, request.providers, result);

            result.whenComplete((pair, error) -> {
                if (error != null) {
                    future.complete(null);
                }
                else {
                    future.complete(new ImportTarget(pair.getFirst(), pair.getSecond()));
                }
            });
        });
        return future;
    }

    private CoroutineStep<ImportTarget, VirtualFile> importProjectStep(UIAccess uiAccess) {
        return CallSubroutine.<ImportTarget, VirtualFile>call(continuation -> importProjectSubroutine(uiAccess));
    }

    private Coroutine<ImportTarget, VirtualFile> importProjectSubroutine(UIAccess uiAccess) {
        return Coroutine.<ImportTarget, Void>first(CodeExecution.<ImportTarget, Void>apply(target -> null))
            // Create the temp project + module via the import provider
            .then(CallSubroutine.<Void, Project>call(continuation -> {
                ImportTarget target = continuation.getCopyableUserData(IMPORT_TARGET);
                return NewOrImportModuleUtil.importProject(target.context(), target.provider(), uiAccess);
            }))
            .then(CodeExecution.<Project, VirtualFile>apply((project, continuation) -> {
                // set file as context var - so we can try to reopen it
                continuation.putCopyableUserData(Project.KEY, project);
                return project.getBaseDir();
            }));
    }

    private record ImportTarget(ModuleImportContext context, ModuleImportProvider<ModuleImportContext> provider) {
    }

    private static class ImportRequest {
        private final Path file;
        private final List<ModuleImportProvider> providers;
        private final String expectedProjectPath;

        private @Nullable VirtualFile openExistingDir;
        private boolean cancelled;

        ImportRequest(Path file, List<ModuleImportProvider> providers, String expectedProjectPath) {
            this.file = file;
            this.providers = providers;
            this.expectedProjectPath = expectedProjectPath;
        }

        boolean needsImport() {
            return !cancelled && openExistingDir == null;
        }
    }
}
