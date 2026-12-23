/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.undoRedo;

import consulo.document.Document;
import consulo.document.DocumentReference;
import consulo.document.DocumentReferenceManager;
import consulo.project.Project;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.annotation.RequiredUIAccess;

import org.jspecify.annotations.Nullable;

/**
 * @author anna
 * @since 2011-11-08
 */
public class FinishMarkAction extends BasicUndoableAction {
    
    private final StartMarkAction myStartAction;
    private boolean myGlobal = false;
    private @Nullable String myCommandName = null;
    private DocumentReference myReference;

    private FinishMarkAction(DocumentReference reference, StartMarkAction action) {
        super(reference);
        myReference = reference;
        myStartAction = action;
    }

    @Override
    public void undo() {
    }

    @Override
    public void redo() {
    }

    @Override
    public boolean isGlobal() {
        return myGlobal;
    }

    public void setGlobal(boolean isGlobal) {
        myStartAction.setGlobal(isGlobal);
        myGlobal = isGlobal;
    }

    public void setCommandName(String commandName) {
        myStartAction.setCommandName(commandName);
        myCommandName = commandName;
    }

    public @Nullable String getCommandName() {
        return myCommandName;
    }

    public DocumentReference getAffectedDocument() {
        return myReference;
    }

    @RequiredUIAccess
    public static void finish(Project project, Document document, @Nullable StartMarkAction startAction) {
        if (startAction == null) {
            return;
        }
        if (project.isDisposed()) {
            // no command can run for it any more, and the mark must not outlive it
            StartMarkAction.markFinished(project);
            return;
        }
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(ProjectLocalize.commandFinish())
            .run(() -> {
                DocumentReference reference = DocumentReferenceManager.getInstance().create(document);
                ProjectUndoManager.getInstance(project).undoableActionPerformed(new FinishMarkAction(reference, startAction));
                StartMarkAction.markFinished(project);
            });
    }
}
