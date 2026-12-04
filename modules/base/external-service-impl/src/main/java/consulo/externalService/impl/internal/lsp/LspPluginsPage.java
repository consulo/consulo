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
package consulo.externalService.impl.internal.lsp;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.container.plugin.PluginId;
import consulo.externalService.plugin.PluginsPage;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The plugins page of the language server is the Plugins view of the client: opening it, or searching it, tells the
 * client to show the plugin, or to search with the query - what the filters of the query match the client asks with
 * {@code consulo/plugins/search}.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.LSP)
public class LspPluginsPage implements PluginsPage {
    public static final String SHOW_METHOD = "consulo/plugins/show";

    private final LspClients myClients;

    @Inject
    public LspPluginsPage(LspClients clients) {
        myClients = clients;
    }

    @RequiredUIAccess
    @Override
    public void open(@Nullable Project project, @Nullable PluginId pluginId) {
        LspRequestContext context = myClients.find(project);
        if (context == null) {
            return;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("ids", pluginId == null ? List.of() : List.of(pluginId.getIdString()));
        context.notify(SHOW_METHOD, params);
    }

    @RequiredUIAccess
    @Override
    public void search(@Nullable Project project, String query) {
        LspRequestContext context = myClients.find(project);
        if (context == null) {
            return;
        }
        // the client searches with the query as it is, and asks consulo/plugins/search what its filters match
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("query", query);
        context.notify(SHOW_METHOD, params);
    }
}
