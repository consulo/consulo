/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.fileEditor.impl.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.RoamingType;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.fileEditor.*;
import consulo.fileEditor.internal.AcceptedFileEditorProvider;
import consulo.fileEditor.internal.FileEditorProviderManagerEx;
import consulo.fileEditor.text.TextEditorProvider;
import consulo.project.DumbService;
import consulo.util.collection.ContainerUtil;
import consulo.util.concurrent.coroutine.Continuation;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CallSubroutine;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * @author Anton Katilin
 * @author Vladimir Kondratyev
 */
@Singleton
@ServiceImpl
@State(name = "FileEditorProviderManager", storages = @Storage(value = "fileEditorProviderManager", roamingType = RoamingType.DISABLED))
public final class FileEditorProviderManagerImpl extends FileEditorProviderManagerEx
    implements PersistentStateComponent<FileEditorProviderManagerState> {
    private static final Key<AcceptState> ACCEPT_STATE = Key.create("file.editor.providers.accept.state");

    private final Application myApplication;
    private FileEditorProviderManagerState myState = new FileEditorProviderManagerState();

    @Inject
    public FileEditorProviderManagerImpl(Application application) {
        myApplication = application;
    }

    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, List<AcceptedFileEditorProvider<?>>> getProvidersAsync() {
        Coroutine<FileEditorRequest<VirtualFile>, AcceptState> coroutine = Coroutine.first(
            CodeExecution.<FileEditorRequest<VirtualFile>, AcceptState>apply((request, continuation) -> {
                AcceptState state = new AcceptState(request);
                continuation.putUserData(ACCEPT_STATE, state);
                return state;
            })
        );

        // the list is taken when the coroutine is built: a provider registered later is seen by the next open
        // the text editor is asked last: it loads the document under a read lock, and is not needed at all when another
        // provider hides it - so a file with its own editor opens while a write action is running
        List<FileEditorProvider<?>> textProviders = new ArrayList<>();
        for (FileEditorProvider<?> provider : myApplication.getExtensionPoint(FileEditorProvider.class).getExtensionList()) {
            if (provider instanceof TextEditorProvider) {
                textProviders.add(provider);
            }
            else {
                coroutine = coroutine.then(CallSubroutine.call(continuation -> askProvider(provider, continuation)));
            }
        }
        for (FileEditorProvider<?> provider : textProviders) {
            coroutine = coroutine.then(CallSubroutine.call(continuation -> askProvider(provider, continuation)));
        }

        return coroutine.then(CodeExecution.apply(AcceptState::result));
    }

    /**
     * The accept coroutine of one provider, followed by a step which keeps its answer. A provider which cannot work
     * while indexes are being built is not asked at all.
     */
    @SuppressWarnings("NullAway")
    private static <V> Coroutine<AcceptState, AcceptState> askProvider(FileEditorProvider<V> provider, Continuation<?> continuation) {
        AcceptState acceptState = acceptState(continuation);
        FileEditorRequest<VirtualFile> request = acceptState.myRequest;
        if (request.project().isDisposed() || !request.file().isValid()
            || DumbService.isDumb(request.project()) && !DumbService.isDumbAware(provider)
            || provider instanceof TextEditorProvider && acceptState.isDefaultEditorHidden()) {
            return Coroutine.first(CodeExecution.apply(state -> state));
        }

        return Coroutine.first(CodeExecution.<AcceptState, FileEditorRequest<VirtualFile>>apply(state -> state.myRequest))
            .then(CallSubroutine.call(provider.acceptAsync()))
            .then(CodeExecution.<V, AcceptState>apply((result, c) -> {
                AcceptState state = acceptState(c);
                if (result != null) {
                    state.myAccepted.add(new AcceptedFileEditorProvider<>(provider, result));
                }
                return state;
            }));
    }

    private static AcceptState acceptState(Continuation<?> continuation) {
        return Objects.requireNonNull(continuation.getUserData(ACCEPT_STATE), "accept state");
    }

    private static final class AcceptState {
        private final FileEditorRequest<VirtualFile> myRequest;
        private final List<AcceptedFileEditorProvider<?>> myAccepted = new ArrayList<>();

        private AcceptState(FileEditorRequest<VirtualFile> request) {
            myRequest = request;
        }

        private boolean isDefaultEditorHidden() {
            return ContainerUtil.exists(myAccepted, it -> it.provider().getPolicy() == FileEditorPolicy.HIDE_DEFAULT_EDITOR);
        }

        private List<AcceptedFileEditorProvider<?>> result() {
            List<AcceptedFileEditorProvider<?>> accepted = new ArrayList<>(myAccepted);
            // Throw out default editors provider if necessary
            if (ContainerUtil.exists(accepted, it -> it.provider().getPolicy() == FileEditorPolicy.HIDE_DEFAULT_EDITOR)) {
                accepted.removeIf(it -> it.provider() instanceof TextEditorProvider);
            }
            // Sort editors according policies
            accepted.sort((o1, o2) -> MyComparator.ourInstance.compare(o1.provider(), o2.provider()));
            return accepted;
        }
    }

    @Override
    public @Nullable FileEditorProvider<?> getProvider(String editorTypeId) {
        return myApplication.getExtensionPoint(FileEditorProvider.class)
            .findFirstSafe(provider -> provider.getEditorTypeId().equals(editorTypeId));
    }

    @Override
    public FileEditorProviderManagerState getState() {
        return myState;
    }

    @Override
    public void loadState(FileEditorProviderManagerState state) {
        myState = state;
    }

    public void providerSelected(FileEditorComposite composite) {
        if (!(composite instanceof FileEditorWithProviderComposite fileEditorWithProviderComposite)) {
            return;
        }
        FileEditorProvider[] providers = fileEditorWithProviderComposite.getProviders();
        if (providers.length < 2) {
            return;
        }
        myState.getSelectedProviders().put(computeKey(providers), composite.getSelectedEditorWithProvider().provider().getEditorTypeId());
    }

    private static String computeKey(FileEditorProvider[] providers) {
        return StringUtil.join(ContainerUtil.map(providers, FileEditorProvider::getEditorTypeId), ",");
    }

    public @Nullable FileEditorProvider getSelectedFileEditorProvider(
        EditorHistoryManager editorHistoryManager,
        VirtualFile file,
        FileEditorProvider[] providers
    ) {
        FileEditorProvider provider = editorHistoryManager.getSelectedProvider(file);
        if (provider != null || providers.length < 2) {
            return provider;
        }
        String id = myState.getSelectedProviders().get(computeKey(providers));
        return id == null ? null : getProvider(id);
    }

    private static final class MyComparator implements Comparator<FileEditorProvider> {
        public static final MyComparator ourInstance = new MyComparator();

        private static double getWeight(FileEditorProvider provider) {
            return provider instanceof WeighedFileEditorProvider ? ((WeighedFileEditorProvider) provider).getWeight() : Double.MAX_VALUE;
        }

        @Override
        public int compare(FileEditorProvider provider1, FileEditorProvider provider2) {
            int i1 = provider1.getPolicy().ordinal();
            int i2 = provider2.getPolicy().ordinal();
            if (i1 != i2) {
                return i1 - i2;
            }
            double value = getWeight(provider1) - getWeight(provider2);
            return value > 0 ? 1 : value < 0 ? -1 : 0;
        }
    }
}
