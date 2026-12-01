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
package consulo.execution.debug.impl.internal.lsp;

import consulo.disposer.Disposer;
import consulo.lsp.server.LspRequestContext;
import consulo.util.dataholder.Key;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The debug sessions of one client, stopped when the client goes away.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
public final class LspDapSessions {
    private static final Key<LspDapSessions> KEY = Key.create(LspDapSessions.class);
    private static final Object LOCK = new Object();

    private final LspRequestContext myContext;
    private final Map<String, LspDapSession> mySessions = new ConcurrentHashMap<>();

    private LspDapSessions(LspRequestContext context) {
        myContext = context;
    }

    public static LspDapSessions of(LspRequestContext context) {
        LspDapSessions sessions = context.getUserData(KEY);
        if (sessions != null) {
            return sessions;
        }
        synchronized (LOCK) {
            sessions = context.getUserData(KEY);
            if (sessions == null) {
                sessions = new LspDapSessions(context);
                Disposer.register(context.getDisposable(), sessions::dispose);
                context.putUserData(KEY, sessions);
            }
            return sessions;
        }
    }

    public LspDapSession get(String id) {
        return mySessions.computeIfAbsent(id, key -> new LspDapSession(key, myContext, () -> mySessions.remove(key)));
    }

    private void dispose() {
        for (LspDapSession session : List.copyOf(mySessions.values())) {
            session.dispose();
        }
        mySessions.clear();
    }
}
