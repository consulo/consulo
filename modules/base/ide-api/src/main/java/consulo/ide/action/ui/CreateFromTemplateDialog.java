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
package consulo.ide.action.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateParseException;
import consulo.ide.util.BackgroundRead;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/**
 * Creates a file from a template. The user is asked for the name of the file and the attributes of the template which are not known, a
 * template whose attributes are all known is created at once.
 */
public final class CreateFromTemplateDialog {
    /**
     * @param element           what was created
     * @param enteredAttributes what the user entered, by the name of the attribute. The name of the file is not one of them
     */
    public record Result(PsiElement element, Map<String, String> enteredAttributes) {
    }

    private CreateFromTemplateDialog() {
    }

    /**
     * @return whether {@link #createAsync} has to show something to the user before it creates the file, or instead of creating it
     */
    @RequiredReadAction
    public static boolean hasSomethingToAsk(
        PsiDirectory directory,
        FileTemplate template,
        @Nullable AttributesDefaults attributesDefaults,
        @Nullable Map<String, Object> defaultProperties
    ) {
        CreateFromTemplateRequest request = new CreateFromTemplateRequest(directory, template, attributesDefaults, defaultProperties);
        return request.getParseError() != null || request.hasSomethingToAsk();
    }

    /**
     * @param defaultProperties the known variables, {@code null} for the default ones
     * @return completed on the UI thread. It is completed exceptionally when the user has cancelled the dialog, and when nothing could be
     * created: the user was told about that already
     */
    @RequiredUIAccess
    public static CompletableFuture<Result> createAsync(
        PsiDirectory directory,
        FileTemplate template,
        @Nullable AttributesDefaults attributesDefaults,
        @Nullable Map<String, Object> defaultProperties
    ) {
        return BackgroundRead
            .compute(
                directory.getProject(),
                () -> new CreateFromTemplateRequest(directory, template, attributesDefaults, defaultProperties)
            )
            .thenCompose(CreateFromTemplateDialog::create);
    }

    @RequiredUIAccess
    private static CompletableFuture<Result> create(CreateFromTemplateRequest request) {
        FileTemplateParseException parseError = request.getParseError();
        if (parseError != null) {
            return fail(request, parseError);
        }

        if (Application.get().isUnitTestMode()) {
            FileTemplate template = request.getTemplate();
            return createNow(request, template.getName() + "." + template.getExtension());
        }
        if (!request.hasSomethingToAsk()) {
            return createNow(request, null);
        }

        Project project = request.getProject();
        CreateFromTemplateDialogDescriptor descriptor = new CreateFromTemplateDialogDescriptor(request);
        return project.getApplication().getInstance(DialogService.class).build(project, descriptor).showAsync()
            // every frontend rejects a cancelled dialog in its own way
            .exceptionallyCompose(error -> CompletableFuture.failedFuture(new CancellationException()))
            .thenApply(value -> new Result(descriptor.getCreatedElement(), descriptor.getEnteredAttributes()));
    }

    @RequiredUIAccess
    private static CompletableFuture<Result> createNow(CreateFromTemplateRequest request, @Nullable String fileName) {
        try {
            PsiElement element = request.createElement(fileName, Map.of());
            return element == null
                ? CompletableFuture.failedFuture(new CancellationException())
                : CompletableFuture.completedFuture(new Result(element, Map.of()));
        }
        catch (Exception e) {
            return fail(request, e);
        }
    }

    @RequiredUIAccess
    private static CompletableFuture<Result> fail(CreateFromTemplateRequest request, Exception e) {
        request.createErrorBox(e).showAsync(request.getProject());
        return CompletableFuture.failedFuture(new CancellationException());
    }
}
