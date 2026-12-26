// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.documentation.render;

import consulo.application.Application;
import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.event.EditorFactoryEvent;
import consulo.codeEditor.event.EditorFactoryListener;
import consulo.codeEditor.event.FoldingListener;
import consulo.colorScheme.event.EditorColorsListener;
import consulo.component.messagebus.MessageBusConnection;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ui.style.StyleManager;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

public final class DocRenderItemUpdaterListeners {
    private static final Key<Disposable> LISTENERS_DISPOSABLE = Key.create("doc.render.listeners.disposable");

    private DocRenderItemUpdaterListeners() {
    }

    public static void disposeListeners(Editor editor) {
        Disposable existingDisposable = editor.getUserData(LISTENERS_DISPOSABLE);
        if (existingDisposable == null) {
            return;
        }
        Disposer.dispose(existingDisposable);
        editor.putUserData(LISTENERS_DISPOSABLE, null);
    }

    public static @Nullable Disposable setupListeners(Editor editor) {
        Disposable existingDisposable = editor.getUserData(LISTENERS_DISPOSABLE);
        if (existingDisposable != null) {
            return null;
        }

        Disposable disposable = Disposable.newDisposable("DocRenderItemUpdaterListeners");
        editor.putUserData(LISTENERS_DISPOSABLE, disposable);

        MessageBusConnection connection = Application.get().getMessageBus().connect(disposable);
        connection.subscribe(EditorColorsListener.class, scheme -> DocRenderItemUpdater.updateRenderers(editor, true));
        Disposer.register(
            disposable,
            StyleManager.get().addChangeListener((oldStyle, newStyle) -> DocRenderItemUpdater.updateRenderers(editor, true))
        );

        DocRenderFrontend frontend = DocRenderFrontend.getInstance();
        frontend.install(editor, disposable);
        editor.getFoldingModel().addListener(new MyFoldingListener(), disposable);
        Disposer.register(disposable, () -> frontend.clearCaches(editor));
        EditorFactory.getInstance().addEditorFactoryListener(new EditorFactoryListener() {
            @Override
            public void editorReleased(EditorFactoryEvent event) {
                if (event.getEditor() == editor) {
                    // this ensures renderers are not kept for the released editors
                    Disposer.dispose(disposable);
                }
            }
        }, disposable);
        return disposable;
    }

    private static final class MyFoldingListener implements FoldingListener {
        @Override
        public void beforeFoldRegionDisposed(FoldRegion region) {
            if (region instanceof CustomFoldRegion customFoldRegion
                && customFoldRegion.getRenderer() instanceof DocRenderer renderer) {
                renderer.dispose();
            }
        }
    }
}
