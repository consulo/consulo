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
package consulo.execution.coverage.impl.internal;

import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupTracker;
import consulo.codeEditor.internal.CaretPixelLocationProvider;
import consulo.codeEditor.internal.CaretPixelLocationProvider.CaretPixelLocation;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.event.DocumentEvent;
import consulo.document.event.DocumentListener;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.LightPopup;
import consulo.ui.Point2D;
import consulo.ui.PopupOptions;
import consulo.ui.RelativePoint2D;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionToolbar;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

/**
 * What a click on the coverage mark of a line shows: the actions, and the report of the line below them. An editor has
 * one at most.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
public final class CoverageLinePopup {
    private static final Key<LightPopup> ACTIVE_POPUP = Key.create("CoverageLinePopup.activePopup");

    private CoverageLinePopup() {
    }

    /**
     * @param report     may be empty
     * @param disposable disposed with the popup
     */
    @RequiredUIAccess
    static void show(Editor editor, int line, ActionToolbar toolbar, LocalizeValue report, Disposable disposable) {
        hide(editor);

        LightPopup popup = LightPopup.create(PopupOptions.builder().disableRequestFocus().build());

        DockLayout content = DockLayout.create(Space.NONE);
        content.top(toolbar.getUIComponent());
        if (report.isNotEmpty()) {
            content.center(createReport(report));
        }
        popup.setContent(content);

        popup.addCloseListener(event -> {
            if (editor.getUserData(ACTIVE_POPUP) == popup) {
                editor.putUserData(ACTIVE_POPUP, null);
            }
            Disposer.dispose(disposable);
        });
        editor.putUserData(ACTIVE_POPUP, popup);

        // the report is about the text as it was
        UIAccess uiAccess = UIAccess.current();
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(DocumentEvent event) {
                uiAccess.giveIfNeed(popup::close);
            }
        }, disposable);

        EditorPopupTracker.show(editor, popup, editor.getLineHeight(), () -> getLocation(editor, line));
    }

    @RequiredUIAccess
    public static void hide(Editor editor) {
        LightPopup popup = editor.getUserData(ACTIVE_POPUP);
        if (popup != null) {
            popup.close();
        }
    }

    public static @Nullable LightPopup getActivePopup(Editor editor) {
        return editor.getUserData(ACTIVE_POPUP);
    }

    @RequiredUIAccess
    private static Component createReport(LocalizeValue report) {
        VerticalLayout lines = VerticalLayout.create(Space.NONE);
        for (String line : report.get().stripTrailing().split("\n")) {
            lines.add(Label.create(LocalizeValue.of(keepIndent(line))));
        }
        lines.paddingBuilder().allSet(Space.MEDIUM).apply();
        return lines;
    }

    /**
     * A label may drop the spaces its text starts with.
     */
    private static String keepIndent(String line) {
        String text = line.stripLeading();
        return "\u00A0".repeat(line.length() - text.length()) + text;
    }

    private static @Nullable RelativePoint2D getLocation(Editor editor, int line) {
        Document document = editor.getDocument();
        if (line >= document.getLineCount()) {
            return null;
        }
        CaretPixelLocation location = editor instanceof CaretPixelLocationProvider provider
            ? provider.getOffsetPixelLocation(document.getLineStartOffset(line))
            : null;
        // an editor which cannot tell where its text is still gets the popup
        Point2D point = location == null ? new Point2D(0, 0) : new Point2D(location.x(), location.y());
        return RelativePoint2D.of(editor.getContentUIComponent(), point);
    }
}
