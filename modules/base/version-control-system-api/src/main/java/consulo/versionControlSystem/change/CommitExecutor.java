/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.versionControlSystem.change;

import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

/**
 * @author max
 */
public interface CommitExecutor {
    
    LocalizeValue getActionText();

    CommitSession createCommitSession(CommitContext commitContext);

    /**
     * @see consulo.versionControlSystem.commit.CommitWorkflowHandler#getExecutor(String)
     */
    default @Nullable String getId() {
        return null;
    }

    /**
     * Whether executor can be run without local changes.
     */
    default boolean areChangesRequired() {
        return true;
    }

    /**
     * Whether pre-commit checks {@link consulo.versionControlSystem.checkin.CheckinHandler} and {@link consulo.versionControlSystem.checkin.CommitCheck}
     * need to be fully completed before actual commit via {@link CommitSession#execute}.
     *
     * @see consulo.versionControlSystem.checkin.CommitCheck.ExecutionOrder#LATE
     */
    default boolean requiresSyncCommitChecks() {
        return false;
    }

    /**
     * Whether executor can handle committing of a part of a file.
     */
    default boolean supportsPartialCommit() {
        return false;
    }
}
