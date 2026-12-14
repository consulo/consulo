/*
 * Copyright 2000-2013 JetBrains s.r.o.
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

package consulo.language.editor.impl.internal.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.application.concurrent.ApplicationConcurrency;
import consulo.codeEditor.Editor;
import consulo.codeEditor.event.EditorMouseEvent;
import consulo.codeEditor.event.EditorMouseMotionListener;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.language.editor.ui.preview.PreviewHintProvider;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.PsiCompiledElement;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.LightPopup;
import consulo.ui.PopupOptions;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.ModifiedInputDetails;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.Maps;
import consulo.util.dataholder.Key;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Shows a preview for the element under the mouse pointer while Shift is held, in a popup at that element.
 * <p>
 * The UI thread only tells where the pointer is and shows what was found: the PSI is read in background, in a read action
 * which gives way to a write action.
 */
@Singleton
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
public class ElementPreviewManager implements Disposable {
    private static final Logger LOG = Logger.getInstance(ElementPreviewManager.class);

    private static final Key<Disposable> EDITOR_LISTENERS = Key.create("element.preview.listeners");

    /**
     * Where the pointer was last seen in an editor: a key press says nothing about the pointer.
     */
    private static final Key<Integer> LAST_POINTER_OFFSET = Key.create("element.preview.pointer.offset");

    private static final int SHOW_DELAY_MS = 100;

    /**
     * What a provider has found for an element, kept with the provider which makes the component of it.
     */
    private record FoundPreview<V>(PreviewHintProvider<V> provider, V preview, int anchorOffset) {
        @RequiredReadAction
        static <V> @Nullable FoundPreview<V> find(PreviewHintProvider<V> provider, PsiElement element, int anchorOffset) {
            V preview = provider.findPreview(element);
            return preview == null ? null : new FoundPreview<>(provider, preview, anchorOffset);
        }

        @RequiredUIAccess
        Component createComponent() {
            return provider.createPreviewComponent(preview);
        }
    }

    /**
     * The result of the background step. Without a preview the popup of the elements before is closed.
     */
    private record FoundPreviews(Collection<PsiElement> elements, @Nullable FoundPreview<?> preview) {
    }

    private final ApplicationConcurrency myApplicationConcurrency;

    private volatile Future<?> myShowRequest = CompletableFuture.completedFuture(null);

    /**
     * this collection should not keep strong references to the elements
     *
     * @link getPsiElementsAt()
     */
    private volatile @Nullable Collection<PsiElement> myElements;

    private @Nullable LightPopup myPopup;
    private @Nullable Disposable myPopupListeners;

    private final EditorMouseMotionListener myEditorMouseMotionListener = new EditorMouseMotionListener() {
        @Override
        @RequiredUIAccess
        public void mouseMoved(EditorMouseEvent event) {
            pointerMoved(event.getEditor(), event.getOffset(), isShiftDown(event));
        }
    };

    @Inject
    public ElementPreviewManager(ApplicationConcurrency applicationConcurrency) {
        myApplicationConcurrency = applicationConcurrency;
    }

    /**
     * The pointer is at the offset of the editor, or off its text when the offset is negative. With Shift held the
     * preview of the element there is asked for; a preview which is shown is closed once the pointer has left its element.
     */
    @RequiredUIAccess
    public void pointerMoved(Editor editor, int offset, boolean shiftDown) {
        if (editor.isOneLineMode() || editor.getProject() == null) {
            return;
        }

        editor.putUserData(LAST_POINTER_OFFSET, offset);

        myShowRequest.cancel(false);
        Collection<PsiElement> elements = myElements;
        if (elements == null) {
            if (offset >= 0 && shiftDown) {
                requestShow(editor, offset);
            }
        }
        else {
            requestHide(editor, offset, elements);
        }
    }

    /**
     * The popup of the preview which is shown now.
     */
    @RequiredUIAccess
    public @Nullable LightPopup getShownPopup() {
        return myPopup;
    }

    private static boolean isShiftDown(EditorMouseEvent event) {
        if (event.getInputDetails() instanceof ModifiedInputDetails details) {
            return details.withShift();
        }
        return event.getMouseEvent().isShiftDown();
    }

    @RequiredUIAccess
    public void unregisterEditor(Editor editor) {
        Disposable listeners = editor.getUserData(EDITOR_LISTENERS);
        if (listeners != null) {
            editor.putUserData(EDITOR_LISTENERS, null);
            editor.putUserData(LAST_POINTER_OFFSET, null);
            Disposer.dispose(listeners);
        }
    }

    /**
     * Whether the file of the editor has previews is found in background; the listeners are added on the UI thread after it.
     */
    public void registerListeners(Editor editor) {
        if (editor.isOneLineMode()) {
            return;
        }

        Project project = editor.getProject();
        if (project == null || project.isDisposed()) {
            return;
        }

        ReadAction.nonBlocking(() -> isSupportedEditor(project, editor))
            .expireWith(this)
            .expireWhen(() -> project.isDisposed() || editor.isDisposed())
            .finishOnUiThread(Application::getAnyModalityState, supported -> {
                if (supported && !editor.isDisposed() && editor.getUserData(EDITOR_LISTENERS) == null) {
                    addListeners(editor);
                }
            })
            .submitDefault();
    }

    @RequiredReadAction
    private static boolean isSupportedEditor(Project project, Editor editor) {
        PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        return psiFile != null && !(psiFile instanceof PsiCompiledElement) && isSupportedFile(psiFile);
    }

    @RequiredUIAccess
    private void addListeners(Editor editor) {
        Disposable listeners = Disposable.newDisposable("element preview listeners");

        editor.addEditorMouseMotionListener(myEditorMouseMotionListener);
        Disposer.register(listeners, () -> editor.removeEditorMouseMotionListener(myEditorMouseMotionListener));

        Disposable keyListener = editor.getContentUIComponent().addKeyPressedListener(event -> {
            Integer offset = editor.getUserData(LAST_POINTER_OFFSET);
            if (offset != null && offset >= 0 && event.getInputDetails().getKeyCode() == KeyCode.SHIFT && myElements == null) {
                myShowRequest.cancel(false);
                requestShow(editor, offset);
            }
        });
        Disposer.register(listeners, keyListener);

        editor.putUserData(EDITOR_LISTENERS, listeners);
    }

    /**
     * Waits a little, for the pointer to stop, off the UI thread; then the preview is found in background and shown on
     * the UI thread.
     */
    private void requestShow(Editor editor, int offset) {
        myShowRequest = myApplicationConcurrency.getScheduledExecutorService().schedule(
            () -> ReadAction.nonBlocking(() -> findPreviews(editor, offset))
                .expireWith(this)
                .expireWhen(editor::isDisposed)
                .coalesceBy(this, editor)
                .finishOnUiThread(Application::getDefaultModalityState, found -> showPreview(found, editor, offset))
                .submitDefault(),
            SHOW_DELAY_MS,
            TimeUnit.MILLISECONDS
        );
    }

    /**
     * What the popup is filled with for the element at the offset: found in background under a read lock, made into a
     * component on the UI thread. Gives {@code null} when there is no preview there.
     */
    public CompletableFuture<@Nullable Component> findPreviewComponent(Editor editor, int offset) {
        CompletableFuture<@Nullable Component> result = new CompletableFuture<>();
        ReadAction.nonBlocking(() -> findPreviews(editor, offset))
            .expireWith(this)
            .expireWhen(editor::isDisposed)
            .finishOnUiThread(Application::getAnyModalityState, found -> {
                FoundPreview<?> preview = found == null ? null : found.preview();
                result.complete(preview == null ? null : preview.createComponent());
            })
            .submitDefault()
            .onError(result::completeExceptionally);
        return result;
    }

    /**
     * The pointer has moved: whether it has left the elements the preview is shown for is found in background.
     */
    private void requestHide(Editor editor, int offset, Collection<PsiElement> shown) {
        ReadAction.nonBlocking(() -> !getPsiElementsAt(editor, offset).equals(shown))
            .expireWith(this)
            .expireWhen(editor::isDisposed)
            .coalesceBy(this, editor)
            .finishOnUiThread(Application::getDefaultModalityState, left -> {
                if (left && myElements == shown) {
                    hidePreview();
                }
            })
            .submitDefault();
    }

    @RequiredReadAction
    private @Nullable FoundPreviews findPreviews(Editor editor, int offset) {
        Collection<PsiElement> elements = getPsiElementsAt(editor, offset);
        if (elements.equals(myElements)) {
            return null;
        }

        for (PsiElement element : elements) {
            if (!element.isValid()) {
                return null;
            }
            Project project = element.getProject();
            if (PsiDocumentManager.getInstance(project).isUncommited(editor.getDocument()) || DumbService.getInstance(project).isDumb()) {
                return null;
            }

            PsiFile file = element.getContainingFile();
            for (PreviewHintProvider<?> provider : PreviewHintProvider.EP_NAME.getExtensionList()) {
                try {
                    if (!provider.isSupportedFile(file)) {
                        continue;
                    }

                    FoundPreview<?> found = FoundPreview.find(provider, element, anchorOffset(editor, element, offset));
                    if (found != null) {
                        return new FoundPreviews(elements, found);
                    }
                }
                catch (ProcessCanceledException e) {
                    throw e;
                }
                catch (Exception e) {
                    LOG.error(e);
                }
            }
        }
        return new FoundPreviews(elements, null);
    }

    /**
     * The popup is anchored at the start of the element it describes. An element of another document - an injected one -
     * has no place of its own in the editor, so the popup stays at the pointer.
     */
    @RequiredReadAction
    private static int anchorOffset(Editor editor, PsiElement element, int pointerOffset) {
        PsiFile file = element.getContainingFile();
        Document document = file == null ? null : PsiDocumentManager.getInstance(element.getProject()).getDocument(file);
        if (document != editor.getDocument()) {
            return pointerOffset;
        }
        return element.getTextRange().getStartOffset();
    }

    @RequiredUIAccess
    private void showPreview(@Nullable FoundPreviews found, Editor editor, int offset) {
        if (found == null || editor.isDisposed()) {
            return;
        }

        hidePreview();

        FoundPreview<?> preview = found.preview();
        if (preview == null) {
            return;
        }

        LightPopup popup = LightPopup.create(PopupOptions.builder().disableRequestFocus().arrow().build());
        DockLayout content = DockLayout.create();
        content.center(preview.createComponent());
        content.paddingBuilder().allSet(Space.SMALL).apply();
        popup.setContent(content);
        popup.addCloseListener(event -> {
            if (myPopup == popup) {
                forgetPopup();
            }
        });

        // a change of the text, or a scroll, leaves the popup at a place which is not the element anymore
        Disposable listeners = Disposable.newDisposable("element preview popup");
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                hidePreview();
            }
        }, listeners);
        editor.getScrollingModel().addVisibleAreaListener(event -> hidePreview(), listeners);

        myPopup = popup;
        myPopupListeners = listeners;
        myElements = found.elements();

        int anchorOffset = Math.min(preview.anchorOffset(), editor.getDocument().getTextLength());
        CaretPixelLocation location = editor instanceof CaretPixelLocationProvider provider ? provider.getOffsetPixelLocation(anchorOffset) : null;
        if (location != null) {
            popup.showAt(editor.getContentUIComponent(), location.x(), location.y(), location.height());
        }
        else {
            // an editor which does not say where its text is on screen: the place in its content is the best there is
            java.awt.Point point = editor.offsetToXY(anchorOffset);
            popup.showAt(editor.getContentUIComponent(), point.x, point.y, editor.getLineHeight());
        }
    }

    @RequiredUIAccess
    private void hidePreview() {
        LightPopup popup = myPopup;
        forgetPopup();
        if (popup != null) {
            popup.close();
        }
    }

    private void forgetPopup() {
        myPopup = null;
        myElements = null;

        Disposable listeners = myPopupListeners;
        myPopupListeners = null;
        if (listeners != null) {
            Disposer.dispose(listeners);
        }
    }

    @RequiredReadAction
    private static boolean isSupportedFile(PsiFile psiFile) {
        for (PsiFile file : psiFile.getViewProvider().getAllFiles()) {
            for (PreviewHintProvider<?> provider : PreviewHintProvider.EP_NAME.getExtensionList()) {
                if (provider.isSupportedFile(file)) {
                    return true;
                }
            }
        }
        return false;
    }

    @RequiredReadAction
    private static Collection<PsiElement> getPsiElementsAt(Editor editor, int offset) {
        // the pointer is off the text
        if (offset < 0 || editor.isDisposed()) {
            return Collections.emptySet();
        }

        Project project = editor.getProject();
        if (project == null || project.isDisposed()) {
            return Collections.emptySet();
        }

        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        Document document = editor.getDocument();
        PsiFile psiFile = documentManager.getPsiFile(document);
        if (psiFile == null || psiFile instanceof PsiCompiledElement || !psiFile.isValid()) {
            return Collections.emptySet();
        }

        Set<PsiElement> elements = Collections.newSetFromMap(Maps.newWeakHashMap(4));
        if (documentManager.isCommitted(document)) {
            ContainerUtil.addIfNotNull(elements, InjectedLanguageManager.getInstance(project).findElementAtNoCommit(psiFile, offset));
        }
        for (PsiFile file : psiFile.getViewProvider().getAllFiles()) {
            ContainerUtil.addIfNotNull(elements, file.findElementAt(offset));
        }

        return elements;
    }

    @Override
    public void dispose() {
        myShowRequest.cancel(false);
        forgetPopup();
    }
}
