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
package consulo.lsp.server.impl.internal;

import consulo.lsp.server.impl.internal.protocol.ProgressParams;
import consulo.lsp.server.impl.internal.protocol.WorkDoneProgress;
import consulo.lsp.server.impl.internal.protocol.WorkDoneProgressCreateParams;
import org.jspecify.annotations.Nullable;

/**
 * Tells the client of the background tasks as work done progress: a token is created for a task, then its begin,
 * its reports and its end follow under that token.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public class LspProgressReporter implements LspProgressListener {
    private final LspClient myClient;

    public LspProgressReporter(LspClient client) {
        myClient = client;
    }

    @Override
    public void started(String id, String title) {
        WorkDoneProgressCreateParams create = new WorkDoneProgressCreateParams();
        create.token = id;
        myClient.request("window/workDoneProgress/create", create);

        WorkDoneProgress begin = new WorkDoneProgress();
        begin.kind = WorkDoneProgress.BEGIN;
        begin.title = title;
        send(id, begin);
    }

    @Override
    public void changed(String id, @Nullable String text, int percentage) {
        WorkDoneProgress report = new WorkDoneProgress();
        report.kind = WorkDoneProgress.REPORT;
        report.message = text;
        report.percentage = percentage < 0 ? null : percentage;
        send(id, report);
    }

    @Override
    public void finished(String id) {
        WorkDoneProgress end = new WorkDoneProgress();
        end.kind = WorkDoneProgress.END;
        send(id, end);
    }

    private void send(String id, WorkDoneProgress value) {
        ProgressParams params = new ProgressParams();
        params.token = id;
        params.value = value;
        myClient.notify("$/progress", params);
    }
}
