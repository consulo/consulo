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

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.container.plugin.PluginDescriptor;
import consulo.externalService.impl.internal.plugin.ui.unified.PluginSearchQuery;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Searches the plugins of the repository the way the plugins page does: only the server knows what a filter of the
 * query, such as {@code /extension:*.yaml}, matches.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspPluginSearchHandler implements LspMethodHandler<PluginSearchParams> {
    private final Application myApplication;

    @Inject
    public LspPluginSearchHandler(Application application) {
        myApplication = application;
    }

    @Override
    public String getMethod() {
        return "consulo/plugins/search";
    }

    @Override
    public Class<PluginSearchParams> getParamsClass() {
        return PluginSearchParams.class;
    }

    @Override
    public CompletableFuture<List<String>> handle(LspRequestContext context, PluginSearchParams params) {
        PluginSearchQuery query = PluginSearchQuery.parse(params.query);
        return LspPluginSession.of(context, myApplication).repository(false).thenApply(plugins -> search(plugins, query));
    }

    /**
     * @return the ids of the plugins which the query matches
     */
    static List<String> search(List<PluginDescriptor> plugins, PluginSearchQuery query) {
        String text = query.getText();
        String filter = text == null ? null : text.toLowerCase(Locale.ROOT);
        List<String> ids = new ArrayList<>();
        for (PluginDescriptor plugin : plugins) {
            if (!query.acceptsFilters(plugin)) {
                continue;
            }
            if (filter != null && !plugin.getName().toLowerCase(Locale.ROOT).contains(filter)
                && !plugin.getPluginId().getIdString().toLowerCase(Locale.ROOT).contains(filter)) {
                continue;
            }
            ids.add(plugin.getPluginId().getIdString());
        }
        return ids;
    }
}
