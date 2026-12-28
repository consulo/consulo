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
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.CurrentUICoroutineContext;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.dumb.IndexNotReadyException;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;
import consulo.language.editor.inlay.setting.InlaySettingsOption;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.EditorBoxStyle;
import consulo.language.file.LanguageFileType;
import consulo.language.plain.PlainTextFileType;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.ModalityState;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The text of a provider with the hints it shows for the values the user has chosen so far.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
final class InlayHintsPreview implements Disposable {
    /**
     * @param ready   false when the indices are updated right now
     * @param applier puts the hints into the editor, null when there are none
     */
    private record Hints(boolean ready, @Nullable Runnable applier) {
        private static final Hints NOT_READY = new Hints(false, null);
    }

    private static final int UPDATE_DELAY = 100;
    private static final int DUMB_MODE_DELAY = 1000;

    private final Project myProject;
    private final InlayProviderSettingsModel myModel;
    private final @Nullable InlaySettingsOption myOption;
    private final String myText;
    private final FileType myFileType;
    private final EditorBox myEditorBox;
    private final DockLayout myLayout;

    private @Nullable Future<?> myScheduled;
    private @Nullable Disposable myCollecting;

    @RequiredUIAccess
    InlayHintsPreview(
        Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        InlayProviderSettingsModel model,
        @Nullable InlaySettingsOption option,
        String text,
        Disposable parentDisposable
    ) {
        myProject = project;
        myModel = model;
        myOption = option;
        myText = text;
        LanguageFileType fileType = model.getLanguage().getAssociatedFileType();
        myFileType = fileType == null ? PlainTextFileType.INSTANCE : fileType;

        myEditorBox = editorBoxBuilderFactory.create(project)
            .fileType(myFileType)
            .text(text)
            .multiline()
            .editorFont()
            .viewer()
            // every editor the box makes starts without hints
            .customize(editor -> update())
            .build();
        myEditorBox.addStyle(EditorBoxStyle.INPLACE);

        myLayout = DockLayout.create(Space.NONE).center(myEditorBox);
        myLayout.borderBuilder().allSet().apply();
        Disposer.register(parentDisposable, this);
    }

    Component getComponent() {
        return myLayout;
    }

    /**
     * Collects the hints a moment later, the last call counts.
     */
    @RequiredUIAccess
    void update() {
        schedule(UPDATE_DELAY);
    }

    @RequiredUIAccess
    private void schedule(int delay) {
        cancel();
        myScheduled = UIAccess.current().getScheduler().schedule(this::collect, ModalityState.any(), delay, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void collect() {
        Editor editor = myEditorBox.getEditor();
        if (editor == null) {
            return;
        }
        Disposable collecting = Disposable.newDisposable("InlayHintsPreview");
        Disposer.register(this, collecting);
        myCollecting = collecting;

        DisposableCoroutineScope.launchAsync(
            CurrentUICoroutineContext.of(myProject.coroutineContext()),
            collecting,
            () -> Coroutine
                .first(ReadLock.<Object, Hints>apply(ignored -> collect(editor)))
                .then(UIAction.<Hints, Object>apply(hints -> {
                    if (myCollecting == collecting) {
                        myCollecting = null;
                        Disposer.dispose(collecting);
                        show(editor, hints);
                    }
                    return null;
                }))
        );
    }

    @RequiredReadAction
    private Hints collect(Editor editor) {
        if (DumbService.isDumb(myProject)) {
            return Hints.NOT_READY;
        }

        try {
            String name = "preview." + myFileType.getDefaultExtension();
            PsiFile file = PsiFileFactory.getInstance(myProject).createFileFromText(name, myFileType, myText);
            return new Hints(true, myModel.collectPreview(editor, file, myOption));
        }
        catch (IndexNotReadyException e) {
            return Hints.NOT_READY;
        }
    }

    @RequiredUIAccess
    private void show(Editor editor, Hints hints) {
        if (!hints.ready()) {
            schedule(DUMB_MODE_DELAY);
        }
        else if (hints.applier() != null && !editor.isDisposed()) {
            hints.applier().run();
        }
    }

    private void cancel() {
        Future<?> scheduled = myScheduled;
        if (scheduled != null) {
            myScheduled = null;
            scheduled.cancel(false);
        }
        Disposable collecting = myCollecting;
        if (collecting != null) {
            myCollecting = null;
            Disposer.dispose(collecting);
        }
    }

    @Override
    public void dispose() {
        cancel();
    }
}
