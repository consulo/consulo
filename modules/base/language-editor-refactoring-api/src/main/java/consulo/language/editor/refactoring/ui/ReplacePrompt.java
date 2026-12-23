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
package consulo.language.editor.refactoring.ui;

import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageButtonRole;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.localize.UILocalize;

import java.util.concurrent.CompletableFuture;

/**
 * Asks whether to replace one occurrence - a duplicate of extracted code, say - that the caller has already
 * highlighted and scrolled to. The answers are Replace, Skip, All and Cancel; a dismissal answers Cancel.
 *
 * @author VISTALL
 * @see consulo.language.editor.refactoring.util.DuplicatesReplacer
 * @since 2026-12-23
 */
public final class ReplacePrompt {
    private ReplacePrompt() {
    }

    @RequiredUIAccess
    public static CompletableFuture<ReplaceChoice> showAsync(Project project, LocalizeValue title) {
        return showAsync(project, title, LocalizeValue.empty());
    }

    /**
     * @param title     title of the box, for example the place of the occurrence among the others
     * @param extraText text shown after the question, empty for none
     */
    @RequiredUIAccess
    public static CompletableFuture<ReplaceChoice> showAsync(Project project, LocalizeValue title, LocalizeValue extraText) {
        LocalizeValue text = UILocalize.replacePromptReplaceOccurrenceLabel();
        if (extraText.isNotEmpty()) {
            text = LocalizeValue.join(text, LocalizeValue.space(), extraText);
        }

        return MessageBoxBuilder.<ReplaceChoice>create()
            .id("ReplaceDuplicatesPrompt")
            .asQuestion()
            .title(title)
            .text(text)
            .button(MessageButtonRole.YES, UILocalize.replacePromptReplaceButton(), ReplaceChoice.REPLACE)
            .asDefaultButton()
            .button(MessageButtonRole.NO, UILocalize.replacePromptSkipButton(), ReplaceChoice.SKIP)
            .button(MessageButtonRole.YES_TO_ALL, UILocalize.replacePromptAllButton(), ReplaceChoice.ALL)
            .button(MessageButtonRole.CANCEL, ReplaceChoice.CANCEL)
            .asExitButton()
            .showAsync(project);
    }
}
