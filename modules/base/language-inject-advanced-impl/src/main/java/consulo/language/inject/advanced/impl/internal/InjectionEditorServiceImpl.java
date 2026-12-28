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
package consulo.language.inject.advanced.impl.internal;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.language.inject.advanced.BaseInjection;
import consulo.language.inject.advanced.InjectionEditorService;
import consulo.language.inject.advanced.InjectorUtils;
import consulo.language.inject.advanced.LanguageInjectionSupport;
import consulo.language.inject.advanced.ui.GenericInjectionForm;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogService;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * @author VISTALL
 * @since 2026-12-28
 */
@Singleton
@ServiceImpl
public class InjectionEditorServiceImpl implements InjectionEditorService {
    private final DialogService myDialogService;

    @Inject
    public InjectionEditorServiceImpl(DialogService dialogService) {
        myDialogService = dialogService;
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<BaseInjection> edit(
        @Nullable Component parent,
        Project project,
        BaseInjection injection,
        boolean isNew,
        BooleanSupplier cancelled
    ) {
        LanguageInjectionSupport support = InjectorUtils.findInjectionSupport(injection.getSupportId());
        if (support == null) {
            return showDialog(parent, project, injection.copy());
        }

        if (isNew) {
            return showDialog(parent, project, injection)
                .thenCompose(edited -> readAndReturn(project, () -> support.finishEditing(project, edited, null)));
        }

        // a cancelled dialog is no failure of a coroutine, so it stands between two of them
        return readAndReturn(project, () -> support.startEditing(project, injection))
            .thenCompose(editable -> cancelled.getAsBoolean()
                ? CompletableFuture.failedFuture(new CancellationException())
                : showDialog(parent, project, editable))
            .thenCompose(edited -> readAndReturn(project, () -> support.finishEditing(project, edited, injection)));
    }

    /**
     * @return completed on the UI thread with what is read in the background
     */
    @RequiredUIAccess
    private static CompletableFuture<BaseInjection> readAndReturn(Project project, @RequiredReadAction Supplier<BaseInjection> reader) {
        CoroutineScope scope = CoroutineScope.of(project.coroutineContext());
        // a coroutine completes its future on a thread of its own
        return Coroutine
            .first(ReadLock.<Object, BaseInjection>apply(ignored -> reader.get()))
            .runAsync(scope, null)
            .toFuture()
            .thenApplyAsync(Function.identity(), UIAccess.current());
    }

    @RequiredUIAccess
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BaseInjection> CompletableFuture<T> showDialog(@Nullable Component parent, Project project, T injection) {
        LanguageInjectionSupport support = InjectorUtils.findInjectionSupport(injection.getSupportId());
        InjectionForm<T> form = (InjectionForm<T>)
            (support == null ? new GenericInjectionForm(project, injection) : support.createForm(project, injection));

        InjectionDialogDescriptor<T> descriptor =
            new InjectionDialogDescriptor<>(injection, form, support == null ? null : support.getHelpId(injection));
        Dialog dialog = parent == null ? myDialogService.build(descriptor) : myDialogService.build(parent, descriptor);
        return dialog.showAsync().thenApply(value -> {
            injection.generatePlaces();
            return injection;
        });
    }
}
