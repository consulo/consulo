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

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.lsp.server.LspClients;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The sessions of the clients connected to this server, as they connected. A server works for one client, so the
 * first session works in every project of it.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.LSP)
public class LspClientsImpl implements LspClients {
    private final List<LspSession> mySessions = new CopyOnWriteArrayList<>();

    void add(LspSession session) {
        mySessions.add(session);
    }

    void remove(LspSession session) {
        mySessions.remove(session);
    }

    @Override
    public @Nullable LspRequestContext find(@Nullable Project project) {
        for (LspSession session : mySessions) {
            if (project == null || session.findProject(null) != null) {
                return session;
            }
        }
        return null;
    }
}
