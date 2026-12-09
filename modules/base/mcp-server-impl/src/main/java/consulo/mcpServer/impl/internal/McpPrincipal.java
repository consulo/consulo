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
package consulo.mcpServer.impl.internal;

/**
 * @author VISTALL
 * @since 2026-11-02
 */
public record McpPrincipal(String id, String displayName) {
    public static final McpPrincipal STATIC_TOKEN = new McpPrincipal("static", "Static token");
    /**
     * The agents the AI chats of the IDE start - they get the server with their sessions.
     */
    public static final McpPrincipal AI_AGENT = new McpPrincipal("ai-agent", "AI chat agent");

    /**
     * The client which started the server for itself.
     */
    public static final McpPrincipal LAUNCHER = new McpPrincipal("launcher", "Launcher");

    /**
     * @return whether the client asks the user before it calls a tool, so the server does not ask again about the same call
     */
    public boolean asksUser() {
        return equals(AI_AGENT) || equals(LAUNCHER);
    }

    public static String oauthId(String clientId) {
        return "oauth:" + clientId;
    }

    public static McpPrincipal oauth(String clientId, String clientName) {
        return new McpPrincipal(oauthId(clientId), clientName);
    }
}
