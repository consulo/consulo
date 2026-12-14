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
package consulo.it.codeInsight;

import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorFactory;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.it.internal.HeadlessUIAccess;
import consulo.language.editor.impl.internal.preview.ElementPreviewManager;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.LightPopup;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The preview of the element under the pointer: what to show is found in background under a read lock, and a component
 * comes of it on the UI thread. The sand plugin previews the text of an element of a sand file.
 *
 * @author VISTALL
 * @since 2026-12-14
 */
@ExtendWith(HeadlessProjectExtension.class)
public class ElementPreviewTest {
    private static final long TIMEOUT_SECONDS = 30;

    private static final String TEXT = "class Item {}\n";
    private static final int OFFSET_IN_NAME = TEXT.indexOf("Item") + 1;
    private static final int OFFSET_IN_SPACE = TEXT.indexOf(" Item");

    @Test
    public void componentComesForTheElementAtTheOffset(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("preview.sand", TEXT);
        Editor editor = createEditor(fixture);
        try {
            Component component = manager().findPreviewComponent(editor, OFFSET_IN_NAME).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            assertThat(component instanceof Label).as("the sand preview is a label").isTrue();
            assertThat(((Label) component).getText().get()).isEqualTo("Sand: 'Item' at 6 in preview.sand");
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    @Test
    public void noComponentWhereThereIsNothingToPreview(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("nothing.sand", TEXT);
        Editor editor = createEditor(fixture);
        try {
            ElementPreviewManager manager = manager();

            assertThat(manager.findPreviewComponent(editor, OFFSET_IN_SPACE).get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .as("white space has no preview")
                .isNull();
            assertThat(manager.findPreviewComponent(editor, -1).get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .as("the pointer off the text")
                .isNull();
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    @Test
    public void noComponentForAFileWithoutPreviews(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("plain.txt", TEXT);
        Editor editor = createEditor(fixture);
        try {
            assertThat(manager().findPreviewComponent(editor, OFFSET_IN_NAME).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isNull();
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    @Test
    public void componentWaitsForTheWriteActionAndTheUIThreadIsFreeMeanwhile(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("later.sand", TEXT);
        Editor editor = createEditor(fixture);
        try {
            CountDownLatch releaseWrite = new CountDownLatch(1);
            CompletableFuture<Void> write = holdWriteAction(releaseWrite);
            CompletableFuture<Component> component;
            try {
                component = manager().findPreviewComponent(editor, OFFSET_IN_NAME);

                assertThat(isDoneWithin(component, 500)).as("the element is found under a read lock").isFalse();
                assertThat(HeadlessUIAccess.INSTANCE.giveAsync(() -> true)).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            finally {
                releaseWrite.countDown();
            }

            assertThat(write).succeedsWithin(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(component.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) instanceof Label).isTrue();
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    @Test
    public void popupIsShownForShiftHoverAndClosedWhenThePointerLeaves(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("popup.sand", TEXT);
        Editor editor = createEditor(fixture);
        try {
            ElementPreviewManager manager = manager();

            // without Shift a move asks for nothing
            onUIThread(() -> manager.pointerMoved(editor, OFFSET_IN_NAME, false));
            assertThat(shownPopupWithin(manager, 500)).as("no preview without Shift").isNull();

            onUIThread(() -> manager.pointerMoved(editor, OFFSET_IN_NAME, true));
            LightPopup popup = shownPopupWithin(manager, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
            assertThat(popup != null).as("the preview popup is shown").isTrue();
            assertThat(popup.isVisible()).isTrue();

            // a move inside the element keeps the popup
            onUIThread(() -> manager.pointerMoved(editor, OFFSET_IN_NAME + 1, false));
            assertThat(isClosedWithin(manager, 500)).as("the pointer is still over the element").isFalse();

            onUIThread(() -> manager.pointerMoved(editor, 1, false));
            assertThat(isClosedWithin(manager, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS))).as("the pointer has left the element").isTrue();
            assertThat(popup.isVisible()).isFalse();
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    @Test
    public void popupIsClosedWhenThePointerGoesOffTheText(CodeInsightTestFixture fixture) throws Exception {
        fixture.configureByText("off.sand", TEXT);
        Editor editor = createEditor(fixture);
        try {
            ElementPreviewManager manager = manager();

            onUIThread(() -> manager.pointerMoved(editor, OFFSET_IN_NAME, true));
            assertThat(shownPopupWithin(manager, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS)) != null).isTrue();

            onUIThread(() -> manager.pointerMoved(editor, -1, false));
            assertThat(isClosedWithin(manager, TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS))).isTrue();
        }
        finally {
            releaseEditor(fixture, editor);
        }
    }

    private static void onUIThread(Runnable action) throws Exception {
        HeadlessUIAccess.INSTANCE.giveAsync(() -> {
            action.run();
            return true;
        }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static @Nullable LightPopup shownPopup(ElementPreviewManager manager) throws Exception {
        return HeadlessUIAccess.INSTANCE.giveAsync(manager::getShownPopup).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Waits for a popup to be shown; {@code null} when there is none after the time.
     */
    private static @Nullable LightPopup shownPopupWithin(ElementPreviewManager manager, long millis) throws Exception {
        long deadline = System.currentTimeMillis() + millis;
        while (true) {
            LightPopup popup = shownPopup(manager);
            if (popup != null || System.currentTimeMillis() >= deadline) {
                return popup;
            }
            Thread.sleep(20);
        }
    }

    private static boolean isClosedWithin(ElementPreviewManager manager, long millis) throws Exception {
        long deadline = System.currentTimeMillis() + millis;
        while (true) {
            if (shownPopup(manager) == null) {
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            Thread.sleep(20);
        }
    }

    private static ElementPreviewManager manager() {
        return Application.get().getInstance(ElementPreviewManager.class);
    }

    private static Editor createEditor(CodeInsightTestFixture fixture) {
        Project project = fixture.getProject();
        return project.getUIAccess().giveAsync(() -> EditorFactory.getInstance().createEditor(fixture.getDocument(), project)).join();
    }

    private static void releaseEditor(CodeInsightTestFixture fixture, Editor editor) {
        fixture.getProject().getUIAccess().giveAsync(() -> {
            EditorFactory.getInstance().releaseEditor(editor);
            return null;
        }).join();
    }

    private static CompletableFuture<Void> holdWriteAction(CountDownLatch release) {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(() -> WriteAction.run(() -> {
            started.countDown();
            await(release);
        }));
        await(started);
        return write;
    }

    private static boolean isDoneWithin(CompletableFuture<?> future, long millis) {
        try {
            future.get(millis, TimeUnit.MILLISECONDS);
            return true;
        }
        catch (TimeoutException e) {
            return false;
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
