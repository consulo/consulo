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
package consulo.lsp.ide.impl.internal;

import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.TaskInfo;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * One background task, with what was last told about it.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspBackgroundTask {
    private final String myId;
    private final TaskInfo myInfo;
    private final ProgressIndicator myIndicator;

    private @Nullable String myText;
    private int myPercentage = Integer.MIN_VALUE;
    private boolean myWasRunning;

    public LspBackgroundTask(String id, TaskInfo info, ProgressIndicator indicator) {
        myId = id;
        myInfo = info;
        myIndicator = indicator;
    }

    public String getId() {
        return myId;
    }

    public TaskInfo getInfo() {
        return myInfo;
    }

    public ProgressIndicator getIndicator() {
        return myIndicator;
    }

    public void markRunning() {
        myWasRunning = true;
    }

    public boolean wasRunning() {
        return myWasRunning;
    }

    /**
     * @return whether this differs from what was told last
     */
    public boolean update(@Nullable String text, int percentage) {
        if (Objects.equals(myText, text) && myPercentage == percentage) {
            return false;
        }
        myText = text;
        myPercentage = percentage;
        return true;
    }
}
