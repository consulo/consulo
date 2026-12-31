// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.application.dumb.DumbAware;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.LineBookmark;
import consulo.bookmark.localize.BookmarkLocalize;
import consulo.codeEditor.CodeInsightColors;
import consulo.codeEditor.DocumentMarkupModel;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.HighlighterLayer;
import consulo.codeEditor.markup.MarkupModelEx;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.ActionManager;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.image.Image;
import consulo.util.lang.xml.XmlStringUtil;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class GutterLineBookmarkRenderer extends GutterIconRenderer implements DumbAware {
    private final LineBookmark myBookmark;
    private volatile @Nullable WeakReference<RangeHighlighter> myReference;

    GutterLineBookmarkRenderer(LineBookmark bookmark) {
        myBookmark = bookmark;
    }

    public LineBookmark getBookmark() {
        return myBookmark;
    }

    private Project getProject() {
        return myBookmark.getProvider().getProject();
    }

    private BookmarksManager getManager() {
        return BookmarksManager.getInstance(getProject());
    }

    private BookmarkType getType() {
        BookmarkType type = getManager().getType(myBookmark);
        return type == null ? BookmarkType.DEFAULT : type;
    }

    private static int getLayer() {
        return HighlighterLayer.ERROR + 1;
    }

    private @Nullable MarkupModelEx getMarkup(boolean create) {
        Document document = myBookmark.getLine() < 0 ? null : FileDocumentManager.getInstance().getCachedDocument(myBookmark.getFile());
        return document == null ? null : DocumentMarkupModel.forDocument(document, getProject(), create);
    }

    @Nullable RangeHighlighter getHighlighter() {
        WeakReference<RangeHighlighter> reference = myReference;
        RangeHighlighter highlighter = reference == null ? null : reference.get();
        if (highlighter != null) {
            return highlighter;
        }
        MarkupModelEx markup = getMarkup(false);
        if (markup != null) {
            for (RangeHighlighter it : markup.getAllHighlighters()) {
                if (equals(it.getGutterIconRenderer())) {
                    return it;
                }
            }
        }
        return null;
    }

    @Override
    public Image getIcon() {
        return getType().getGutterIcon();
    }

    @Override
    public Alignment getAlignment() {
        return Alignment.RIGHT;
    }

    @Override
    public @Nullable AnAction getClickAction() {
        return ActionManager.getInstance().getAction("ToggleBookmark");
    }

    @Override
    public @Nullable AnAction getMiddleButtonClickAction() {
        return ActionManager.getInstance().getAction("EditBookmark");
    }

    @Override
    public @Nullable ActionGroup getPopupMenuActions() {
        return (ActionGroup) ActionManager.getInstance().getAction("popup@BookmarkContextMenu");
    }

    @Override
    public LocalizeValue getTooltipValue() {
        BookmarkType type = getType();
        LocalizeValue result = BookmarkLocalize.bookmarkText();
        if (type != BookmarkType.DEFAULT) {
            result = LocalizeValue.join(" ", result, LocalizeValue.of(String.valueOf(type.getMnemonic())));
        }

        List<BookmarkGroup> groups = getManager().getGroups(myBookmark);
        String description = groups.size() == 1 ? groups.getFirst().getDescription(myBookmark) : null;
        if (description != null && !description.isEmpty()) {
            result = LocalizeValue.join(": ", result, LocalizeValue.of(XmlStringUtil.escapeText(description)));
        }

        LocalizeValue shortcut = type == BookmarkType.DEFAULT ? getShortcut() : getShortcut(type.getMnemonic());
        return shortcut.isEmpty() ? result : LocalizeValue.join(result, LocalizeValue.of(" ("), shortcut, LocalizeValue.of(")"));
    }

    private static LocalizeValue getShortcut() {
        LocalizeValue toggle = KeymapUtil.getFirstKeyboardShortcutTextValue("ToggleBookmark");
        return toggle.isEmpty() ? toggle : BookmarkLocalize.bookmarkShortcutToToggle(toggle);
    }

    private static LocalizeValue getShortcut(char mnemonic) {
        LocalizeValue toggle = KeymapUtil.getFirstKeyboardShortcutTextValue("ToggleBookmark" + mnemonic);
        LocalizeValue jump = KeymapUtil.getFirstKeyboardShortcutTextValue("GotoBookmark" + mnemonic);
        if (toggle.isNotEmpty() && jump.isNotEmpty()) {
            return BookmarkLocalize.bookmarkShortcutToToggleAndJump(toggle, jump);
        }
        if (toggle.isNotEmpty()) {
            return BookmarkLocalize.bookmarkShortcutToToggle(toggle);
        }
        return jump.isEmpty() ? getShortcut() : BookmarkLocalize.bookmarkShortcutToJump(jump);
    }

    private void createHighlighter() {
        MarkupModelEx markup = getMarkup(true);
        // the document may be shorter than it was when the bookmark was saved
        if (markup == null || myBookmark.getLine() >= Math.max(1, markup.getDocument().getLineCount())) {
            return;
        }
        RangeHighlighter highlighter =
            markup.addPersistentLineHighlighter(CodeInsightColors.BOOKMARKS_ATTRIBUTES, myBookmark.getLine(), getLayer());
        if (highlighter != null) {
            highlighter.setGutterIconRenderer(this);
            highlighter.setErrorStripeTooltip(getTooltipValue().get());
            myReference = new WeakReference<>(highlighter);
        }
    }

    private void releaseHighlighter() {
        RangeHighlighter highlighter = getHighlighter();
        if (highlighter != null) {
            highlighter.dispose();
        }
        myReference = null;
    }

    void refreshHighlighter(BooleanSupplier release) {
        Project project = getProject();
        if (project.isDisposed()) {
            return;
        }
        project.getUIAccess().give(() -> {
            if (project.isDisposed()) {
                return;
            }
            if (release.getAsBoolean()) {
                releaseHighlighter();
                return;
            }

            RangeHighlighter existingHighlighter = getHighlighter();
            if (existingHighlighter == null || !existingHighlighter.isValid()) {
                myReference = null;
                createHighlighter();
            }
            else {
                existingHighlighter.setGutterIconRenderer(null);
                existingHighlighter.setGutterIconRenderer(this);
            }
        });
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this || other instanceof GutterLineBookmarkRenderer that && that.myBookmark.equals(myBookmark);
    }

    @Override
    public int hashCode() {
        return myBookmark.hashCode();
    }
}
