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
package consulo.language.editor.impl.internal.lsp;

import consulo.application.concurrent.coroutine.ReadLock;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.language.editor.impl.internal.daemon.ShowIntentionsPass;
import consulo.language.editor.internal.intention.CachedIntentions;
import consulo.language.editor.internal.intention.IntentionActionWithTextCaching;
import consulo.language.editor.internal.intention.IntentionGroup;
import consulo.language.editor.internal.intention.IntentionsInfo;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.protocol.Range;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The actions Alt+Enter shows at a position of a document, collected the way the popup collects them.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
final class LspIntentions {
    /**
     * @return what puts the caret and the selection of the editor at the range and collects the actions there
     */
    static Coroutine<Object, Optional<CachedIntentions>> collect(Project project, Editor editor, Range range) {
        return Coroutine.first(UIAction.<Object, Integer>apply(ignored -> select(project, editor, range)))
            .then(ReadLock.<Integer, Optional<CachedIntentions>>apply(offset -> {
                PsiFile psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
                if (psiFile == null) {
                    return Optional.empty();
                }
                IntentionsInfo intentions = ShowIntentionsPass.getActionsToShow(editor, psiFile);
                return Optional.of(CachedIntentions.createAndUpdateActions(project, psiFile, editor, intentions));
            }))
            .then(UIAction.<Optional<CachedIntentions>, Optional<CachedIntentions>>apply(cached -> {
                cached.ifPresent(intentions -> {
                    IntentionsInfo syncIntentions = new IntentionsInfo();
                    ShowIntentionsPass.getActionsToShowSync(editor, intentions.getFile(), syncIntentions, -1);
                    intentions.addActions(syncIntentions);
                });
                return cached;
            }));
    }

    /**
     * Puts the caret at the start of the range and selects the range when it is not empty - a refactoring like Extract
     * Method works on the selection.
     *
     * @return the offset of the caret
     */
    @RequiredUIAccess
    static int select(Project project, Editor editor, Range range) {
        Document document = editor.getDocument();
        PsiDocumentManager.getInstance(project).commitDocument(document);
        int start = LspPositions.toOffset(document, range.start);
        int end = LspPositions.toOffset(document, range.end);
        editor.getCaretModel().moveToOffset(start);
        if (end > start) {
            editor.getSelectionModel().setSelection(start, end);
        }
        else {
            editor.getSelectionModel().removeSelection();
        }
        return start;
    }

    /**
     * @return the actions of the popup which change code, in the order the popup shows them
     */
    static List<IntentionActionWithTextCaching> codeActions(CachedIntentions intentions) {
        List<IntentionActionWithTextCaching> result = new ArrayList<>();
        for (IntentionActionWithTextCaching action : intentions.getAllActions()) {
            IntentionGroup group = intentions.getGroup(action);
            if (group != IntentionGroup.EMPTY_ACTION && group != IntentionGroup.GUTTER) {
                result.add(action);
            }
        }
        return result;
    }

    static boolean isFix(CachedIntentions intentions, IntentionActionWithTextCaching action) {
        IntentionGroup group = intentions.getGroup(action);
        return group == IntentionGroup.ERROR || group == IntentionGroup.INSPECTION;
    }

    private LspIntentions() {
    }
}
