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
package consulo.execution.impl.internal.lsp;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import consulo.application.Application;
import consulo.component.persist.StateJsonSerializer;
import consulo.execution.RunManager;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.impl.internal.configuration.RunManagerImpl;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.protocol.Position;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The runs of the client are its launches - the entries of {@code launch.json}, there the only place they are kept. An entry
 * of Consulo names the run type and its factory and holds the options of that type, as the options class of the type binds
 * them, and the steps before the run:
 * <pre>
 * { "type": "consulo", "request": "launch", "name": "...", "runType": "...", "factory": "...", "options": { ... }, "beforeRun": [ ... ] }
 * </pre>
 * A run type whose options are not bound to JSON is described by the place it was run from instead ({@code "at"}), and is made
 * from that place again when launched.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
public final class LspLaunchEntries {
    public static final String LAUNCH_TYPE = "consulo";
    public static final String REMEMBER_METHOD = "consulo/launch/remember";

    private static final String RUN_TYPE = "runType";
    private static final String FACTORY = "factory";
    private static final String AT = "at";

    // the keys of the JSON of a configuration which an entry names otherwise, or which the client has no use for
    private static final String CONFIGURATION_TYPE = "type";
    private static final String CONFIGURATION_FACTORY = "factoryName";
    private static final String CONFIGURATION_TEMPORARY = "temporary";

    private static final Gson GSON = new Gson();

    private LspLaunchEntries() {
    }

    /**
     * @return whether the launch is an entry which describes its run itself, rather than one which names a place in a document
     */
    public static boolean isEntry(JsonObject launch) {
        return launch.has(RUN_TYPE);
    }

    /**
     * @return the entry the client keeps for the configuration, which ran from the given place of the document
     */
    @RequiredUIAccess
    public static JsonObject toEntry(Project project, RunnerAndConfigurationSettings settings, String uri, Position position) {
        JsonObject entry = new JsonObject();
        entry.addProperty("type", LAUNCH_TYPE);
        entry.addProperty("request", "launch");
        entry.addProperty("name", settings.getName());

        JsonObject configuration = configurationJson(project, settings);
        if (configuration != null) {
            for (Map.Entry<String, JsonElement> property : configuration.entrySet()) {
                switch (property.getKey()) {
                    case "name", CONFIGURATION_TEMPORARY -> {
                    }
                    case CONFIGURATION_TYPE -> entry.add(RUN_TYPE, property.getValue());
                    case CONFIGURATION_FACTORY -> entry.add(FACTORY, property.getValue());
                    default -> entry.add(property.getKey(), property.getValue());
                }
            }
            return entry;
        }

        // the options of the type are not bound to JSON: the entry tells where it runs from
        if (settings.getType() != null) {
            entry.addProperty(RUN_TYPE, settings.getType().getId());
        }
        JsonObject at = new JsonObject();
        at.addProperty("uri", uri);
        at.addProperty("line", position.line);
        at.addProperty("character", position.character);
        entry.add(AT, at);
        return entry;
    }

    /**
     * Gives the client the entry of a configuration which ran from a place of a document, to keep among its launches: a run is
     * always kept in the file of the launches, where it can be changed and run again.
     */
    @RequiredUIAccess
    public static void remember(LspRequestContext context, Project project, RunnerAndConfigurationSettings settings, String uri, Position position) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("uri", uri);
        params.put("entry", GSON.fromJson(toEntry(project, settings, uri, position), Map.class));
        context.notify(REMEMBER_METHOD, params);
    }

    /**
     * Takes a configuration made for a launch out of the project again once it started: the launches of the client are where
     * runs are kept, and a configuration left behind would give the next run from the same place another name.
     */
    @RequiredUIAccess
    public static void forget(Project project, RunnerAndConfigurationSettings settings) {
        if (!project.isDisposed() && settings.isTemporary()) {
            RunManager.getInstance(project).removeConfiguration(settings);
        }
    }

    /**
     * @return the place the run of an entry is made from, when its type is not bound to JSON
     */
    public static @Nullable JsonObject findPlace(JsonObject launch) {
        JsonElement at = launch.get(AT);
        return at != null && at.isJsonObject() ? at.getAsJsonObject() : null;
    }

    /**
     * Makes the configuration an entry describes. It is added to the project as a temporary one, which the steps before the run
     * and the executors expect of a configuration, but the entry stays the place it is kept.
     */
    @RequiredUIAccess
    public static RunnerAndConfigurationSettings fromEntry(Project project, String name, JsonObject launch) throws IOException {
        JsonObject configuration = new JsonObject();
        configuration.addProperty("name", name);
        for (Map.Entry<String, JsonElement> property : launch.entrySet()) {
            switch (property.getKey()) {
                // the keys of the launch itself, which the client and the debug adapter use
                case "type", "request", "name", "noDebug", "__sessionId", "__configurationTarget", AT -> {
                }
                case RUN_TYPE -> configuration.add(CONFIGURATION_TYPE, property.getValue());
                case FACTORY -> configuration.add(CONFIGURATION_FACTORY, property.getValue());
                default -> configuration.add(property.getKey(), property.getValue());
            }
        }
        configuration.addProperty(CONFIGURATION_TEMPORARY, true);

        RunManagerImpl runManager = RunManagerImpl.getInstanceImpl(project);
        RunnerAndConfigurationSettings settings = runManager.loadConfigurationFromJson(
            GSON.toJson(configuration).getBytes(StandardCharsets.UTF_8),
            serializer()
        );
        if (settings == null) {
            throw new IOException("The run type " + configuration.get(CONFIGURATION_TYPE) + " is not known");
        }
        return settings;
    }

    @RequiredUIAccess
    private static @Nullable JsonObject configurationJson(Project project, RunnerAndConfigurationSettings settings) {
        try {
            byte[] json = RunManagerImpl.getInstanceImpl(project).toJson(settings, serializer());
            if (json == null) {
                return null;
            }
            JsonElement parsed = JsonParser.parseString(new String(json, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        }
        catch (IOException e) {
            return null;
        }
    }

    private static StateJsonSerializer serializer() {
        return Application.get().getInstance(StateJsonSerializer.class);
    }
}
