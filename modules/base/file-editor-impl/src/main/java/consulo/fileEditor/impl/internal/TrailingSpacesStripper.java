/*
 * Copyright 2000-2015 JetBrains s.r.o.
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

import consulo.application.Application;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.codeEditor.Caret;
import consulo.codeEditor.Editor;
import consulo.codeEditor.VisualPosition;
import consulo.codeEditor.impl.EditorSettingsExternalizable;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.document.Document;
import consulo.document.DocumentRunnable;
import consulo.document.DocumentWindow;
import consulo.document.FileDocumentManager;
import consulo.document.event.FileDocumentManagerListener;
import consulo.document.internal.DocumentEx;
import consulo.fileEditor.TrailingSpacesOptionsProvider;
import consulo.project.Project;
import consulo.project.ProjectLocator;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.dataholder.Key;
import consulo.util.lang.CharArrayUtil;
import consulo.util.lang.ShutDownTracker;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.util.List;
import java.util.*;

public final class TrailingSpacesStripper implements FileDocumentManagerListener {
    /**
     * The settings of the editor with what is overridden for the file.
     */
    private record SaveOptions(boolean strip, boolean changedLinesOnly, boolean keepOnCaretLine, boolean ensureNewLine) {
        static SaveOptions of(@Nullable VirtualFile file) {
            EditorSettingsExternalizable settings = EditorSettingsExternalizable.getInstance();
            String stripTrailingSpaces = settings.getStripTrailingSpaces();
            boolean strip = !stripTrailingSpaces.equals(EditorSettingsExternalizable.STRIP_TRAILING_SPACES_NONE);
            boolean changedLinesOnly = !stripTrailingSpaces.equals(EditorSettingsExternalizable.STRIP_TRAILING_SPACES_WHOLE);
            boolean keepOnCaretLine = settings.isKeepTrailingSpacesOnCaretLine();
            boolean ensureNewLine = settings.isEnsureNewLineAtEOF();

            TrailingSpacesOptionsProvider.Options options = findOptions(file);
            return options == null
                ? new SaveOptions(strip, changedLinesOnly, keepOnCaretLine, ensureNewLine)
                : new SaveOptions(
                    Objects.requireNonNullElse(options.getStripTrailingSpaces(), strip),
                    Objects.requireNonNullElse(options.getChangedLinesOnly(), changedLinesOnly),
                    Objects.requireNonNullElse(options.getKeepTrailingSpacesOnCaretLine(), keepOnCaretLine),
                    Objects.requireNonNullElse(options.getEnsureNewLineAtEOF(), ensureNewLine)
                );
        }

        private static TrailingSpacesOptionsProvider.@Nullable Options findOptions(@Nullable VirtualFile file) {
            Project project = file == null ? null : ProjectLocator.getInstance().guessProjectForFile(file);
            return project == null
                ? null
                : Application.get()
                    .getExtensionPoint(TrailingSpacesOptionsProvider.class)
                    .computeSafeIfAny(provider -> provider.getOptions(project, file));
        }
    }

    private static final Key<Boolean> DISABLE_FOR_FILE_KEY = Key.create("DISABLE_TRAILING_SPACE_STRIPPER_FOR_FILE_KEY");

    private final Set<Document> myDocumentsToStripLater = new HashSet<>();

    @Override
    @RequiredUIAccess
    public void beforeAllDocumentsSaving() {
        Set<Document> documentsToStrip = new HashSet<>(myDocumentsToStripLater);
        myDocumentsToStripLater.clear();
        for (Document document : documentsToStrip) {
            strip(document);
        }
    }

    @Override
    @RequiredUIAccess
    public void beforeDocumentSaving(Document document) {
        strip(document);
    }

    @RequiredUIAccess
    private void strip(final Document document) {
        if (!document.isWritable()) {
            return;
        }
        FileDocumentManager fileDocumentManager = FileDocumentManager.getInstance();
        VirtualFile file = fileDocumentManager.getFile(document);
        if (file == null || !file.isValid() || Boolean.TRUE.equals(DISABLE_FOR_FILE_KEY.get(file))) {
            return;
        }

        SaveOptions options = SaveOptions.of(file);
        boolean doStrip = options.strip();
        boolean ensureEOL = options.ensureNewLine();

        if (doStrip) {
            boolean success = strip(document, options.changedLinesOnly(), options.keepOnCaretLine());
            if (!success) {
                myDocumentsToStripLater.add(document);
            }
        }

        int lines = document.getLineCount();
        if (ensureEOL && lines > 0) {
            final int start = document.getLineStartOffset(lines - 1);
            final int end = document.getLineEndOffset(lines - 1);
            if (start != end) {
                final CharSequence content = document.getCharsSequence();
                Application.get().runWriteAction(new DocumentRunnable(document, null) {
                    @Override
                    public void run() {
                        CommandProcessor.getInstance().runUndoTransparentAction(() -> {
                            if (CharArrayUtil.containsOnlyWhiteSpaces(content.subSequence(start, end)) && doStrip) {
                                document.deleteString(start, end);
                            }
                            else {
                                document.insertString(end, "\n");
                            }
                        });
                    }
                });
            }
        }
    }

    // clears line modification flags except lines which was not stripped because the caret was in the way
    public void clearLineModificationFlags(Document document) {
        if (document instanceof DocumentWindow) {
            document = ((DocumentWindow)document).getDelegate();
        }
        if (!(document instanceof DocumentEx documentEx)) {
            return;
        }

        Editor activeEditor = getActiveEditor(document);

        // when virtual space enabled, we can strip whitespace anywhere
        boolean isVirtualSpaceEnabled = activeEditor == null || activeEditor.getSettings().isVirtualSpace();

        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (Boolean.TRUE.equals(DISABLE_FOR_FILE_KEY.get(file))) {
            return;
        }
        SaveOptions options = SaveOptions.of(file);
        boolean doStrip = options.strip();
        boolean inChangedLinesOnly = options.changedLinesOnly();

        int[] caretLines;
        if (activeEditor != null && inChangedLinesOnly && doStrip && !isVirtualSpaceEnabled) {
            List<Caret> carets = activeEditor.getCaretModel().getAllCarets();
            caretLines = new int[carets.size()];
            for (int i = 0; i < carets.size(); i++) {
                Caret caret = carets.get(i);
                caretLines[i] = caret.getLogicalPosition().line;
            }
        }
        else {
            caretLines = ArrayUtil.EMPTY_INT_ARRAY;
        }
        documentEx.clearLineModificationFlagsExcept(caretLines);
    }

    private static Editor getActiveEditor(Document document) {
        Component focusOwner = IdeFocusManager.getGlobalInstance().getFocusOwner();
        DataContext dataContext = DataManager.getInstance().getDataContext(focusOwner);
        boolean isDisposeInProgress = Application.get().isDisposeInProgress(); // ignore caret placing when exiting
        Editor activeEditor = isDisposeInProgress ? null : dataContext.getData(Editor.KEY);
        if (activeEditor != null && activeEditor.getDocument() != document) {
            activeEditor = null;
        }
        return activeEditor;
    }

    public static boolean strip(Document document, boolean inChangedLinesOnly, boolean skipCaretLines) {
        if (document instanceof DocumentWindow) {
            document = ((DocumentWindow)document).getDelegate();
        }
        if (!(document instanceof DocumentEx documentEx)) {
            return true;
        }
        Editor activeEditor = getActiveEditor(document);

        List<Caret> carets = activeEditor == null ? Collections.emptyList() : activeEditor.getCaretModel().getAllCarets();
        List<VisualPosition> visualCarets = new ArrayList<>(carets.size());
        int[] caretOffsets = new int[carets.size()];
        for (int i = 0; i < carets.size(); i++) {
            Caret caret = carets.get(i);
            visualCarets.add(caret.getVisualPosition());
            caretOffsets[i] = caret.getOffset();
        }

        boolean markAsNeedsStrippingLater = documentEx.stripTrailingSpaces(
            getProject(document, activeEditor),
            inChangedLinesOnly,
            skipCaretLines ? caretOffsets : null
        );

        if (activeEditor != null && !ShutDownTracker.isShutdownHookRunning()) {
            activeEditor.getCaretModel().runBatchCaretOperation(() -> {
                for (int i = 0; i < carets.size(); i++) {
                    Caret caret = carets.get(i);
                    if (caret.isValid()) {
                        caret.moveToVisualPosition(visualCarets.get(i));
                    }
                }
            });
        }

        return !markAsNeedsStrippingLater;
    }

    private static @Nullable Project getProject(Document document, @Nullable Editor editor) {
        if (editor != null) {
            return editor.getProject();
        }
        VirtualFile file = FileDocumentManager.getInstance().getFile(document);
        if (file != null) {
            return ProjectLocator.getInstance().guessProjectForFile(file);
        }
        return null;
    }

    public void documentDeleted(Document doc) {
        myDocumentsToStripLater.remove(doc);
    }

    @Override
    public void unsavedDocumentsDropped() {
        myDocumentsToStripLater.clear();
    }

    public static void setEnabled(VirtualFile file, boolean enabled) {
        DISABLE_FOR_FILE_KEY.set(file, enabled ? null : Boolean.TRUE);
    }

    public static boolean isEnabled(VirtualFile file) {
        return !Boolean.TRUE.equals(DISABLE_FOR_FILE_KEY.get(file));
    }
}
