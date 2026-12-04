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
package consulo.lsp.ide.impl.internal.build;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicImpl;
import consulo.build.ui.BuildViewManager;
import consulo.build.ui.SyncViewManager;
import consulo.build.ui.event.BuildEvent;
import consulo.build.ui.event.EventResult;
import consulo.build.ui.event.FailureResult;
import consulo.build.ui.event.FinishBuildEvent;
import consulo.build.ui.event.FinishEvent;
import consulo.build.ui.event.MessageEvent;
import consulo.build.ui.event.OutputBuildEvent;
import consulo.build.ui.event.SkippedResult;
import consulo.build.ui.event.StartBuildEvent;
import consulo.build.ui.event.StartEvent;
import consulo.build.ui.progress.BuildProgressListener;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.project.event.ProjectManagerListener;
import consulo.util.lang.StringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The builds and the syncs of a project as they run: what the Build tool window shows of them - the steps, their output,
 * the messages, how they ended - goes to the client as {@code consulo/build/event}, so it can show the output live
 * instead of only the result. It listens from the opening of a project on, so the import of the project is followed too.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@TopicImpl(ComponentScope.APPLICATION)
public class LspBuildOutputForwarder implements ProjectManagerListener {
    public static final String METHOD = "consulo/build/event";

    private final LspClients myClients;

    @Inject
    public LspBuildOutputForwarder(LspClients clients) {
        myClients = clients;
    }

    @Override
    public void projectOpened(Project project) {
        BuildViewManager.getInstance(project).addListener(listener(project, "build"), project);
        SyncViewManager.getInstance(project).addListener(listener(project, "sync"), project);
    }

    private BuildProgressListener listener(Project project, String view) {
        return (buildId, event) -> {
            Map<String, Object> params = toParams(view, buildId, event);
            if (params == null) {
                return;
            }
            LspRequestContext context = myClients.find(project);
            if (context != null) {
                context.notify(METHOD, params);
            }
        };
    }

    private static @Nullable Map<String, Object> toParams(String view, Object buildId, BuildEvent event) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("view", view);
        params.put("build", String.valueOf(buildId));
        switch (event) {
            case StartBuildEvent start -> {
                params.put("type", "buildStarted");
                params.put("text", start.getBuildDescriptor().getTitle().get());
            }
            case FinishBuildEvent finish -> {
                params.put("type", "buildFinished");
                params.put("text", finish.getMessage().get());
                params.put("result", result(finish.getResult()));
            }
            case StartEvent start -> {
                params.put("type", "taskStarted");
                params.put("text", start.getMessage().get());
            }
            case FinishEvent finish -> {
                params.put("type", "taskFinished");
                params.put("text", finish.getMessage().get());
                params.put("result", result(finish.getResult()));
            }
            case OutputBuildEvent output -> {
                params.put("type", "output");
                params.put("text", output.getMessage().get());
                params.put("stdout", output.isStdOut());
            }
            case MessageEvent message -> {
                params.put("type", "message");
                params.put("kind", message.getKind().name().toLowerCase(Locale.ROOT));
                params.put("text", plain(message.getMessage().get()));
                String description = plain(message.getDescription().get());
                if (!description.isBlank()) {
                    params.put("description", description);
                }
            }
            default -> {
                return null;
            }
        }
        return params;
    }

    /**
     * A message may be HTML - links into the Build tool window, which the client has not
     */
    private static String plain(String text) {
        return text.indexOf('<') < 0 ? text : StringUtil.stripHtml(text, true);
    }

    private static String result(EventResult result) {
        if (result instanceof FailureResult) {
            return "failure";
        }
        if (result instanceof SkippedResult) {
            return "skipped";
        }
        return "success";
    }
}
