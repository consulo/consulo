// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.versionControlSystem.impl.internal.commit;

import consulo.project.Project;
import consulo.versionControlSystem.VcsConfiguration;
import consulo.versionControlSystem.change.LocalChangeList;

public class ChunkCommitMessagePolicy extends UnifiedCommitMessagePolicy {
    private final VcsConfiguration myVcsConfiguration;

    public ChunkCommitMessagePolicy(Project project) {
        super(project, false);
        myVcsConfiguration = VcsConfiguration.getInstance(project);
    }

    @Override
    public String getInitialMessage(LocalChangeList changeList) {
        return myVcsConfiguration.getTempChunkCommitMessage();
    }

    /**
     * Called before execution of the commit session.
     * Used for persisting of the commit message to the commits messages history (see {@link VcsConfiguration#getRecentMessages()}).
     */
    @Override
    public void saveMessage(LocalChangeList changeList, String message, boolean commit) {
        if (commit) {
            myVcsConfiguration.saveCommitMessage(message);
        }
    }

    @Override
    public void onCommitSuccess(LocalChangeList changeList, boolean allChangesIncluded) {
        cleanupStoredMessage();
    }

    /**
     * Called if the commit message should be removed from the storage
     */
    private void cleanupStoredMessage() {
        saveTempChunkCommitMessage("");
    }

    public void saveTempChunkCommitMessage(String commitMessage) {
        myVcsConfiguration.saveTempChunkCommitMessage(commitMessage);
    }
}
