// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.language.editor.impl.internal.intention.preview;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.progress.EmptyProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.codeEditor.Editor;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.ui.EditorBox;
import consulo.language.psi.PsiFile;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.IdeActions;
import consulo.ui.ex.action.ShortcutSet;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.util.concurrent.CancellablePromise;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Owns the popup which shows, beside another popup, the preview of the item selected there. The preview of an item is
 * computed once and kept for as long as the processor lives, which is as long as the popup it works for.
 */
public class IntentionPreviewPopupUpdateProcessor implements Disposable {
    private static final Logger LOG = Logger.getInstance(IntentionPreviewPopupUpdateProcessor.class);

    static final int MAX_HEIGHT = 300;
    static final int MIN_WIDTH = 300;

    /**
     * For how long the preview shown before stays in place of the one which is being computed.
     */
    private static final int LOADING_DELAY_MS = 500;
    /**
     * The height of a line of the editor font, relative to the size of the font and its line spacing.
     */
    private static final float LINE_HEIGHT_RATIO = 1.3f;

    private final Project myProject;
    private final Function<@Nullable Object, ? extends IntentionPreviewInfo> myFn;

    /**
     * The panels of the items. A panel is shown in the popup again each time its item is selected, in whichever popup
     * there is at the time. The item itself is the key: its index changes when the step hides some of its values, as it
     * does while the project is being indexed.
     */
    private final Map<@Nullable Object, Component> myMultiPanel = new IdentityHashMap<>();
    private @Nullable Component myLoadingPanel;

    private boolean myShow;
    private @Nullable JBPopup myOriginalPopup;
    private @Nullable CancellablePromise<IntentionPreviewInfo> myJob;
    private @Nullable ScheduledFuture<?> myLoading;
    /**
     * Counts the previews asked for, so that one which arrives late is told from the one which is awaited.
     */
    private int myRequest;

    private @Nullable JBPopup myPopup;
    private @Nullable IntentionPreviewComponent myComponent;
    private boolean myJustActivated;
    /**
     * The popup is down because the selected item has no preview, not because the preview was turned off.
     */
    private boolean myNoPreview;

    IntentionPreviewPopupUpdateProcessor(Project project, Function<@Nullable Object, ? extends IntentionPreviewInfo> fn) {
        myProject = project;
        myFn = fn;
    }

    @RequiredUIAccess
    public void updatePopup(@Nullable Object intentionAction) {
        if (!myShow) {
            return;
        }

        JBPopup origPopup = myOriginalPopup;
        if (origPopup == null || origPopup.isDisposed()) {
            return;
        }

        cancelJob();

        Component cached = myMultiPanel.get(intentionAction);
        if (cached != null) {
            select(intentionAction, cached);
            return;
        }

        startLoading();

        // the preview goes to the ui which shows the original popup, whichever ui is the last one attached by then
        UIAccess uiAccess = UIAccess.current();
        int request = myRequest;
        // one preview is computed at a time: a new one cancels the one before it and starts when that one is gone;
        // a write action cancels the computation too, and it starts anew after the write
        CancellablePromise<IntentionPreviewInfo> job = ReadAction.nonBlocking(() -> computePreview(intentionAction))
            .expireWith(this)
            .coalesceBy(this)
            .submit(AppExecutorUtil.getAppExecutorService());
        myJob = job;
        job.onSuccess(info -> {
            if (!uiAccess.isValid()) {
                return;
            }
            uiAccess.give(() -> {
                if (request == myRequest && myShow) {
                    myJob = null;
                    select(intentionAction, renderPreviewSafely(info));
                }
            });
        });
        job.onError(error -> {
            if (!(error instanceof ProcessCanceledException) && !(error instanceof CancellationException)) {
                LOG.error("Cannot compute an intention preview", error);
            }
        });
    }

    /**
     * An action which fails has no preview: the failure is logged, and what is shown meanwhile is not left waiting for
     * a preview which never comes.
     */
    @RequiredReadAction
    private IntentionPreviewInfo computePreview(@Nullable Object intentionAction) {
        try {
            return postprocess(myFn.apply(intentionAction));
        }
        catch (ProcessCanceledException e) {
            // passed on when the computation is cancelled; the action has thrown it by itself otherwise
            ProgressManager.checkCanceled();
        }
        catch (Throwable e) {
            LOG.error("Cannot compute an intention preview", e);
        }
        return IntentionPreviewInfo.EMPTY;
    }

    @RequiredUIAccess
    private Component renderPreviewSafely(IntentionPreviewInfo info) {
        try {
            return renderPreview(info);
        }
        catch (Throwable e) {
            LOG.error("Cannot show an intention preview", e);
            return IntentionPreviewComponent.createNoPreviewPanel();
        }
    }

    /**
     * Until the preview is there: the loading text in a popup which is just being opened, and what the popup shows
     * already otherwise - unless the preview takes long, then the loading text takes its place.
     */
    @RequiredUIAccess
    private void startLoading() {
        if (myNoPreview) {
            // nothing is shown for the item selected before, and nothing is until this one turns out to have a preview
            return;
        }

        if (!isPopupShown()) {
            showPanel(getLoadingPanel());
            return;
        }

        int request = myRequest;
        myLoading = UIAccess.current().getScheduler().schedule(
            () -> {
                if (request == myRequest && myShow && isPopupShown()) {
                    myLoading = null;
                    showPanel(getLoadingPanel());
                }
            },
            myProject.getApplication().getDefaultModalityState(),
            LOADING_DELAY_MS,
            TimeUnit.MILLISECONDS
        );
    }

    @RequiredUIAccess
    private Component getLoadingPanel() {
        Component panel = myLoadingPanel;
        if (panel == null) {
            panel = IntentionPreviewComponent.createLoadingPanel();
            myLoadingPanel = panel;
        }
        return panel;
    }

    private void cancelJob() {
        myRequest++;

        CancellablePromise<IntentionPreviewInfo> job = myJob;
        myJob = null;
        if (job != null) {
            job.cancel();
        }

        ScheduledFuture<?> loading = myLoading;
        myLoading = null;
        if (loading != null) {
            loading.cancel(false);
        }
    }

    @RequiredUIAccess
    private Component renderPreview(IntentionPreviewInfo result) {
        if (result instanceof IntentionPreviewDiffResult diffResult) {
            List<EditorBox> editors = IntentionPreviewEditorsPanel.createEditors(myProject, diffResult.shorten(getMaxLines()));
            if (editors.isEmpty()) {
                return IntentionPreviewComponent.createNoPreviewPanel();
            }
            return new IntentionPreviewEditorsPanel(editors).getComponent();
        }
        if (result instanceof IntentionPreviewInfo.Html html) {
            return IntentionPreviewComponent.createHtmlPanel(html);
        }
        return IntentionPreviewComponent.createNoPreviewPanel();
    }

    /**
     * How many lines all the editors of a preview show together; what is over is cut.
     */
    private static int getMaxLines() {
        EditorColorsScheme scheme = EditorColorsManager.getInstance().getGlobalScheme();
        int lineHeight = Math.max(1, Math.round(scheme.getEditorFontSize() * scheme.getLineSpacing() * LINE_HEIGHT_RATIO));
        return Math.max(2, 2 * MAX_HEIGHT / lineHeight);
    }

    /**
     * Tells which popup the next {@link #updatePopup(Object)} is for.
     *
     * @param popup the popup the preview is shown beside
     */
    public void setup(JBPopup popup) {
        myOriginalPopup = popup;
    }

    public boolean isShown() {
        return myShow && isPopupShown();
    }

    private boolean isPopupShown() {
        JBPopup popup = myPopup;
        return popup != null && !popup.isDisposed();
    }

    @RequiredUIAccess
    public void hide() {
        cancel();
        closePopup();
    }

    public void show() {
        myShow = true;
    }

    private void cancel() {
        cancelJob();
        myShow = false;
        myNoPreview = false;
    }

    /**
     * Closes the popup; the panel it shows stays with the processor.
     */
    @RequiredUIAccess
    private void closePopup() {
        JBPopup popup = myPopup;
        IntentionPreviewComponent component = myComponent;
        myPopup = null;
        myComponent = null;

        if (component != null) {
            component.release();
        }
        if (popup != null && !popup.isDisposed()) {
            popup.cancel();
        }
    }

    @RequiredUIAccess
    private void select(@Nullable Object intentionAction, Component previewComponent) {
        ScheduledFuture<?> loading = myLoading;
        myLoading = null;
        if (loading != null) {
            loading.cancel(false);
        }

        myMultiPanel.put(intentionAction, previewComponent);

        boolean visible = !IntentionPreviewComponent.isNoPreviewPanel(previewComponent) || myJustActivated;
        myJustActivated = false;
        if (!visible) {
            // an item without a preview takes the popup down, and the next one with a preview brings it back
            myNoPreview = true;
            closePopup();
            return;
        }

        myNoPreview = false;
        showPanel(previewComponent);
    }

    /**
     * Shows the panel in the popup, which is opened beside the original popup when it is not there.
     */
    @RequiredUIAccess
    private void showPanel(Component panel) {
        JBPopup origPopup = myOriginalPopup;
        if (origPopup == null || origPopup.isDisposed()) {
            return;
        }

        JBPopup popup = myPopup;
        IntentionPreviewComponent component = myComponent;
        if (popup != null && !popup.isDisposed() && component != null) {
            component.select(panel);
            popup.pack(true, true);
            return;
        }

        IntentionPreviewComponent newComponent = new IntentionPreviewComponent(this::pack);
        newComponent.select(panel);

        JBPopup newPopup = JBPopupFactory.getInstance().createComponentPopupBuilder(newComponent.getComponent(), null)
            .setRequestFocus(false)
            .setCancelOnClickOutside(false)
            .setCancelKeyEnabled(false)
            .createPopup();
        newPopup.addListener(new JBPopupListener() {
            @Override
            public void onClosed(LightweightWindowEvent event) {
                if (myPopup == newPopup) {
                    myPopup = null;
                    myComponent = null;
                }
            }
        });

        myPopup = newPopup;
        myComponent = newComponent;

        newPopup.showBeside(origPopup);
    }

    @RequiredUIAccess
    private void pack() {
        JBPopup popup = myPopup;
        if (popup != null && !popup.isDisposed()) {
            popup.pack(true, true);
        }
    }

    /**
     * Call when the process is just activated via hotkey
     */
    public void activate() {
        myJustActivated = true;
    }

    @Override
    @RequiredUIAccess
    public void dispose() {
        hide();
        myMultiPanel.clear();
        myLoadingPanel = null;
    }

    public static String getShortcutText() {
        return KeymapUtil.getPreferredShortcutText(getShortcutSet().getShortcuts());
    }

    public static ShortcutSet getShortcutSet() {
        return KeymapUtil.getActiveKeymapShortcuts(IdeActions.ACTION_QUICK_JAVADOC);
    }

    @TestOnly
    @RequiredReadAction
    public static @Nullable String getPreviewText(Project project, IntentionAction action, PsiFile originalFile, Editor originalEditor) {
        IntentionPreviewInfo info = getPreviewInfo(project, action, originalFile, originalEditor);
        return info instanceof IntentionPreviewDiffResult diffResult ? diffResult.getNewText() : null;
    }

    /**
     * Returns content of preview:
     * if it's a diff then new content is returned
     * if it's HTML then text representation is returned
     */
    @TestOnly
    @RequiredReadAction
    public static String getPreviewContent(Project project, IntentionAction action, PsiFile originalFile, Editor originalEditor) {
        IntentionPreviewInfo info = getPreviewInfo(project, action, originalFile, originalEditor);
        if (info instanceof IntentionPreviewDiffResult diffResult) {
            return diffResult.getNewText();
        }
        if (info instanceof IntentionPreviewInfo.Html html) {
            return html.content().toString();
        }
        return "";
    }

    private static IntentionPreviewInfo postprocess(IntentionPreviewInfo info) {
        if (info instanceof IntentionPreviewInfo.CustomDiff customDiff) {
            return IntentionPreviewDiffResult.fromCustomDiff(customDiff);
        }
        if (info instanceof IntentionPreviewInfo.MultiFileDiff multiFileDiff) {
            return IntentionPreviewDiffResult.fromMultiDiff(multiFileDiff);
        }
        if (info instanceof IntentionPreviewInfo.Snippet snippet) {
            return IntentionPreviewDiffResult.fromSnippet(snippet);
        }
        return info;
    }

    @TestOnly
    @RequiredReadAction
    public static IntentionPreviewInfo getPreviewInfo(
        Project project,
        IntentionAction action,
        PsiFile originalFile,
        Editor originalEditor
    ) {
        return getPreviewInfo(project, action, originalFile, originalEditor, IntentionPreviewComputable.OFFSET_FROM_EDITOR);
    }

    @TestOnly
    @RequiredReadAction
    public static IntentionPreviewInfo getPreviewInfo(
        Project project,
        IntentionAction action,
        PsiFile originalFile,
        Editor originalEditor,
        int fixOffset
    ) {
        IntentionPreviewInfo info = ProgressManager.getInstance().runProcess(
            () -> new IntentionPreviewComputable(project, action, originalFile, originalEditor, fixOffset).generatePreview(),
            new EmptyProgressIndicator()
        );
        return postprocess(info != null ? info : IntentionPreviewInfo.EMPTY);
    }
}
