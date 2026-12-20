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
package consulo.ai.editor.impl.internal;

import consulo.ai.editor.localize.AIEditorLocalize;
import consulo.annotation.component.ActionImpl;
import consulo.dataContext.DataContext;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionPromoter;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.internal.AnActionWithUIUpdate;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Breaks the line in the AI chat box. In the box it goes before the actions of the editor sharing its key.
 *
 * @author VISTALL
 * @since 2026-12-20
 */
@ActionImpl(id = AIChatNewLineAction.ID)
public final class AIChatNewLineAction extends DumbAwareAction implements AnActionWithUIUpdate, ActionPromoter {
    public static final String ID = "AI.Chat.NewLine";

    public AIChatNewLineAction() {
        super(AIEditorLocalize.actionChatNewLineText(), AIEditorLocalize.actionChatNewLineDescription());
    }

    @RequiredUIAccess
    @Override
    public void updateAtUI(AnActionEvent e) {
        AIChatInputImpl input = e.getData(AIChatInputImpl.KEY);
        e.getPresentation().setEnabledAndVisible(input != null && input.canBreakLine());
    }

    @RequiredUIAccess
    @Override
    public void actionPerformed(AnActionEvent e) {
        AIChatInputImpl input = e.getData(AIChatInputImpl.KEY);
        if (input != null) {
            input.breakLine();
        }
    }

    @Override
    public @Nullable List<AnAction> promote(List<AnAction> actions, DataContext context) {
        return context.getData(AIChatInputImpl.KEY) != null ? List.of(this) : null;
    }
}
