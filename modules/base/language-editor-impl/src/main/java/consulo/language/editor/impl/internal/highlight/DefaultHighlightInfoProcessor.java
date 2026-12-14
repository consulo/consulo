// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.highlight;

import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.language.editor.impl.highlight.HighlightInfoProcessor;
import consulo.language.editor.impl.highlight.HighlightingSession;
import consulo.language.editor.impl.internal.markup.EditorMarkupModel;
import consulo.language.editor.impl.internal.markup.ErrorStripeUpdateManager;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.util.Alarm;
import org.jspecify.annotations.Nullable;

public class DefaultHighlightInfoProcessor extends HighlightInfoProcessor {
    @RequiredUIAccess
    public static void repaintErrorStripeAndIcon(Editor editor, Project project) {
        EditorMarkupModel markup = (EditorMarkupModel)editor.getMarkupModel();
        markup.repaintTrafficLightIcon();
        ErrorStripeUpdateManager.getInstance(project).repaintErrorStripePanel(editor);
    }

    @Override
    public void progressIsAdvanced(HighlightingSession highlightingSession, @Nullable Editor editor, double progress) {
        PsiFile file = highlightingSession.getPsiFile();
        repaintTrafficIcon(file, editor, progress);
    }

    private final Alarm repaintIconAlarm = new Alarm(Alarm.ThreadToUse.SWING_THREAD);

    private void repaintTrafficIcon(PsiFile file, @Nullable Editor editor, double progress) {
        if (Application.get().isCommandLine()) {
            return;
        }

        if (repaintIconAlarm.isEmpty() || progress >= 1) {
            repaintIconAlarm.addRequest(
                () -> {
                    Project myProject = file.getProject();
                    if (myProject.isDisposed()) {
                        return;
                    }
                    Editor myeditor = editor;
                    if (myeditor == null) {
                        myeditor = PsiUtilBase.findEditor(file);
                    }
                    if (myeditor != null && !myeditor.isDisposed()) {
                        repaintErrorStripeAndIcon(myeditor, myProject);
                    }
                },
                50,
                null
            );
        }
    }
}
