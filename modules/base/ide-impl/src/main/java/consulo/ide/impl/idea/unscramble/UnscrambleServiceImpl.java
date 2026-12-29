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
package consulo.ide.impl.idea.unscramble;

import consulo.annotation.component.ServiceImpl;
import consulo.execution.unscramble.StacktraceAnalyzer;
import consulo.execution.unscramble.UnscrambleService;
import consulo.execution.unscramble.UnscrambleSupport;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2023-02-04
 */
@Singleton
@ServiceImpl
public class UnscrambleServiceImpl implements UnscrambleService {
    private final Project myProject;
    private final UnscrambleManager myUnscrambleManager;
    private final DialogService myDialogService;
    private final EditorBoxBuilderFactory myEditorBoxBuilderFactory;

    @Inject
    public UnscrambleServiceImpl(
        Project project,
        UnscrambleManager unscrambleManager,
        DialogService dialogService,
        EditorBoxBuilderFactory editorBoxBuilderFactory
    ) {
        myProject = project;
        myUnscrambleManager = unscrambleManager;
        myDialogService = dialogService;
        myEditorBoxBuilderFactory = editorBoxBuilderFactory;
    }

    @RequiredUIAccess
    @Override
    public void showAsync(@Nullable String stackTrace, @Nullable StacktraceAnalyzer stacktraceAnalyzer) {
        UnscrambleDialogDescriptor descriptor =
            new UnscrambleDialogDescriptor(myProject, myUnscrambleManager, myEditorBoxBuilderFactory, stackTrace, stacktraceAnalyzer);
        myDialogService.build(myProject, descriptor).showAsync().whenComplete((value, error) -> {
            if (error == null) {
                StacktraceAnalysis analysis = descriptor.createAnalysis();
                analysis.start(myProject, () -> askAgain(analysis));
            }
        });
    }

    /**
     * Tells that the unscrambler can not read the stack trace, and gives it back to choose another one.
     */
    @RequiredUIAccess
    private void askAgain(StacktraceAnalysis analysis) {
        UnscrambleSupport unscrambler = analysis.unscrambler();
        LocalizeValue unscramblerName = unscrambler == null ? LocalizeValue.empty() : unscrambler.getName();
        UIAccess uiAccess = UIAccess.current();
        MessageBoxes.okWarning(IdeLocalize.unscrambleFailedMessage(unscramblerName))
            .title(IdeLocalize.unscrambleDialogTitle())
            .showAsync(myProject)
            .whenCompleteAsync((value, error) -> {
                if (!myProject.isDisposed()) {
                    showAsync(analysis.stacktrace(), analysis.analyzer());
                }
            }, uiAccess);
    }
}
