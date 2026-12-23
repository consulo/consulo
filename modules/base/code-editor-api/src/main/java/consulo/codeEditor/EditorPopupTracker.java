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
package consulo.codeEditor;

import consulo.codeEditor.event.CaretEvent;
import consulo.codeEditor.event.CaretListener;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.codeEditor.util.EditorUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.ui.Component;
import consulo.ui.LightPopup;
import consulo.ui.Point2D;
import consulo.ui.RelativePoint2D;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.awt.Rectangle;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Keeps a {@link LightPopup} at a place in an editor while the popup is open - what a popup describing something in
 * the text, rather than the editor as a whole, is shown with.
 * <p/>
 * The place is asked for again whenever the editor scrolls or is resized, its text or its caret changes, or its text
 * moves on screen without either, and the popup is moved to the new answer with {@link LightPopup#moveTo}. It is not
 * opened again, so the focus stays where it is.
 * <p/>
 * The popup never leaves the part of the editor which is on screen: an answer the editor does not show at the moment -
 * a place scrolled out of view - is taken for the nearest place it does show, so the popup waits at the edge its place
 * went out through instead of following it over whatever lies around the editor.
 * <p/>
 * The tracking ends when the popup closes, and with the editor at the latest.
 *
 * @author VISTALL
 * @since 2026-12-23
 */
public final class EditorPopupTracker implements Disposable {
    private final Editor myEditor;
    private final LightPopup myPopup;
    private final int myAnchorHeight;
    private final Supplier<@Nullable RelativePoint2D> myLocation;
    private final UIAccess myUIAccess;

    private final AtomicBoolean myRelocateScheduled = new AtomicBoolean();

    private @Nullable Point2D myPoint;
    private boolean myPointsAtContent;

    @RequiredUIAccess
    private EditorPopupTracker(Editor editor, LightPopup popup, int anchorHeight, Supplier<@Nullable RelativePoint2D> location) {
        myEditor = editor instanceof InjectedEditor injectedEditor ? injectedEditor.getDelegate() : editor;
        myPopup = popup;
        myAnchorHeight = anchorHeight;
        myLocation = location;
        myUIAccess = UIAccess.current();
    }

    /**
     * Opens {@code popup} at the first answer of {@code location} and keeps it at the later ones until it closes.
     *
     * @param anchorHeight height of whatever the point belongs to - the line, for a point at the top of one - so a
     *                     popup with no room on its side of the point goes to the other side of that rather than over
     *                     it, see {@link LightPopup#showAt}
     * @param location     where the popup points. Every answer is a point inside the component the first one named -
     *                     the editor's content component, or one which is scrolled up and down along with it, as its
     *                     gutter is; {@code null} leaves the popup where it is, and opens nothing when it is the first
     *                     answer
     */
    @RequiredUIAccess
    public static EditorPopupTracker show(
        Editor editor,
        LightPopup popup,
        int anchorHeight,
        Supplier<@Nullable RelativePoint2D> location
    ) {
        EditorPopupTracker tracker = new EditorPopupTracker(editor, popup, anchorHeight, location);

        RelativePoint2D first = location.get();
        Component target = first == null ? null : first.getUIComponent();
        if (first == null || target == null) {
            Disposer.dispose(tracker);
            return tracker;
        }

        tracker.myPointsAtContent = target == tracker.myEditor.getContentUIComponent();

        Point2D point = tracker.keepInView(first.getUIPoint());
        tracker.myPoint = point;
        tracker.install();

        popup.showAt(target, point.x(), point.y(), anchorHeight);
        return tracker;
    }

    /**
     * Fits the popup to its content again and asks for the place anew, for a caller which changed what either of them
     * depends on.
     */
    @RequiredUIAccess
    public void revalidate() {
        if (Disposer.isDisposed(this)) {
            return;
        }

        myPopup.pack();
        if (myEditor.getDocument().isInBulkUpdate()) {
            // the editor cannot say where its text is until the update is over
            scheduleRelocate();
        }
        else {
            relocate();
        }
    }

    @RequiredUIAccess
    private void install() {
        myEditor.getScrollingModel().addVisibleAreaListener(event -> relocateWhenOnUIThread(), this);

        myEditor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                scheduleRelocate();
            }
        }, this);

        myEditor.getCaretModel().addCaretListener(new CaretListener() {
            @Override
            public void caretPositionChanged(CaretEvent event) {
                scheduleRelocate();
            }
        }, this);

        if (myEditor instanceof CaretPixelLocationProvider provider) {
            provider.addCaretPixelLocationListener(this::relocateWhenOnUIThread, this);
        }

        myPopup.addCloseListener(event -> Disposer.dispose(this));

        // a popup nobody closes must not keep the editor through what watches it here
        EditorUtil.disposeWithEditor(myEditor, this);
    }

    private void relocateWhenOnUIThread() {
        if (UIAccess.isUIThread()) {
            relocate();
        }
        else {
            scheduleRelocate();
        }
    }

    private void scheduleRelocate() {
        if (!myRelocateScheduled.compareAndSet(false, true)) {
            return;
        }

        myUIAccess.give(() -> {
            myRelocateScheduled.set(false);
            relocate();
        });
    }

    @RequiredUIAccess
    private void relocate() {
        if (Disposer.isDisposed(this)) {
            return;
        }

        RelativePoint2D location = myLocation.get();
        if (location == null) {
            return;
        }

        Point2D point = keepInView(location.getUIPoint());
        if (point.equals(myPoint)) {
            return;
        }

        myPoint = point;
        myPopup.moveTo(point.x(), point.y(), myAnchorHeight);
    }

    /**
     * The point itself while what it belongs to is on screen, and the nearest point which is otherwise.
     * <p/>
     * A point is measured against the editor's content component. Where that component is the scrolled one the part
     * of it on screen is the visible area as it is. Where it is the viewport the part on screen starts at its top and
     * its left, and the text ends {@link CaretPixelLocation#textX()} further right than it is wide - what stands
     * before the text is not scrolled with it.
     * <p/>
     * Only a point of the content component is kept in view sideways: the gutter is not scrolled sideways at all.
     */
    private Point2D keepInView(Point2D point) {
        Rectangle visibleArea = myEditor.getScrollingModel().getVisibleArea();
        CaretPixelLocationProvider provider = myEditor instanceof CaretPixelLocationProvider p ? p : null;
        boolean scrolledWithComponent = provider != null && provider.isLocationScrolledWithComponent();

        int x = point.x();
        if (myPointsAtContent && isKnown(visibleArea.width)) {
            if (scrolledWithComponent) {
                x = clamp(x, visibleArea.x, visibleArea.x + visibleArea.width);
            }
            else {
                CaretPixelLocation caretLocation = provider == null ? null : provider.getCaretPixelLocation();
                if (caretLocation != null) {
                    x = clamp(x, 0, caretLocation.textX() + visibleArea.width);
                }
            }
        }

        int y = point.y();
        if (isKnown(visibleArea.height)) {
            int top = scrolledWithComponent ? visibleArea.y : 0;
            y = clamp(y, top, top + visibleArea.height - myAnchorHeight);
        }

        return x == point.x() && y == point.y() ? point : new Point2D(x, y);
    }

    /**
     * An editor which was not laid out yet, or has nothing to be laid out by, has no visible area to keep to.
     */
    private static boolean isKnown(int extent) {
        return extent > 0 && extent != Integer.MAX_VALUE;
    }

    private static int clamp(int value, int min, int max) {
        return max < min ? min : Math.max(min, Math.min(max, value));
    }

    @Override
    public void dispose() {
    }
}
