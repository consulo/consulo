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
package consulo.language.editor.refactoring.internal;

import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;

import java.util.concurrent.CompletableFuture;

/**
 * A refactoring waiting for the user to look at what it changes.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public interface RefactoringPreview {
    Project getProject();

    /**
     * @return what the refactoring is called
     */
    LocalizeValue getCommandName();

    /**
     * @return what the refactoring changes
     */
    UsageInfo[] getUsages();

    /**
     * Runs the refactoring over the usages the user kept.
     *
     * @return completes on the UI thread once the refactoring is done: {@code true} when it changed the code
     */
    @RequiredUIAccess
    CompletableFuture<Boolean> refactor(UsageInfo[] usages);

    /**
     * Shows the usages in the usage view, with a button which runs the refactoring over those not excluded there.
     */
    @RequiredUIAccess
    void showUsageView();
}
