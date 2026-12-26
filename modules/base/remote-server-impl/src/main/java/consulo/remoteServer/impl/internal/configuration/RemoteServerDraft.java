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
package consulo.remoteServer.impl.internal.configuration;

import consulo.remoteServer.configuration.RemoteServer;

/**
 * A server as it is edited in the settings: its name is given to the server on apply only.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
final class RemoteServerDraft {
    private final RemoteServer<?> myServer;
    private String myName;
    private boolean myNew;

    RemoteServerDraft(RemoteServer<?> server, boolean isNew) {
        myServer = server;
        myName = server.getName();
        myNew = isNew;
    }

    RemoteServer<?> getServer() {
        return myServer;
    }

    String getName() {
        return myName;
    }

    void setName(String name) {
        myName = name;
    }

    boolean isNew() {
        return myNew;
    }

    boolean isModified() {
        return myNew || !myName.equals(myServer.getName());
    }

    void apply() {
        myServer.setName(myName);
        myNew = false;
    }
}
