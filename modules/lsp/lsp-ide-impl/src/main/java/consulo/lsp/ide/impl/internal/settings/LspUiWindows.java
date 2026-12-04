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
package consulo.lsp.ide.impl.internal.settings;

import com.google.gson.Gson;
import consulo.application.Application;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.lsp.server.LspErrorCodes;
import consulo.lsp.server.LspRequestContext;
import consulo.lsp.server.LspResponseException;
import consulo.lsp.ui.impl.internal.LspUIAccess;
import consulo.lsp.ui.impl.internal.LspUiWindow;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The settings pages a client has open: each one is the component of a configurable, which the client draws from what
 * {@link LspUiWindow} tells of it. What changes in the component without the user - an action enabled, a node loaded,
 * a path picked in a dialog of the client - goes to the client as {@code consulo/ui/update}.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class LspUiWindows implements Disposable {
    private static final Logger LOG = Logger.getInstance(LspUiWindows.class);

    private static final Key<LspUiWindows> KEY = Key.create(LspUiWindows.class);

    private static final long POLL_MILLIS = 300;

    private final LspRequestContext myContext;
    private final Map<String, Page> myPages = new ConcurrentHashMap<>();
    private final AtomicInteger myNextId = new AtomicInteger();
    private final Gson myGson = new Gson();

    private LspUiWindows(LspRequestContext context) {
        myContext = context;
    }

    public static LspUiWindows of(LspRequestContext context) {
        synchronized (context) {
            LspUiWindows windows = context.getUserData(KEY);
            if (windows == null) {
                windows = new LspUiWindows(context);
                context.putUserData(KEY, windows);
                Disposer.register(context.getDisposable(), windows);
            }
            return windows;
        }
    }

    private final class Page {
        private final String myId;
        private final Configurable myConfigurable;
        private final LspUiWindow myWindow;
        private final Disposable myDisposable;

        private volatile @Nullable String myLastState;
        private volatile @Nullable ScheduledFuture<?> myPolling;

        private Page(String id, Configurable configurable, LspUiWindow window, Disposable disposable) {
            myId = id;
            myConfigurable = configurable;
            myWindow = window;
            myDisposable = disposable;
        }

        @RequiredUIAccess
        private Map<String, Object> snapshot() {
            Map<String, Object> root = myWindow.serialize();
            myLastState = myGson.toJson(root);
            return root;
        }

        private void poll() {
            LspUIAccess.INSTANCE.giveAsync(() -> {
                if (!myPages.containsKey(myId)) {
                    return null;
                }
                Map<String, Object> root = myWindow.serialize();
                String state = myGson.toJson(root);
                if (state.equals(myLastState)) {
                    return null;
                }
                myLastState = state;
                return root;
            }).whenComplete((root, error) -> {
                if (error != null) {
                    LOG.warn("Settings page " + myId + " cannot be told", error);
                }
                else if (root != null) {
                    Map<String, Object> params = new LinkedHashMap<>();
                    params.put("windowId", myId);
                    params.put("root", root);
                    myContext.notify("consulo/ui/update", params);
                }
            });
        }

        @RequiredUIAccess
        private void close() {
            ScheduledFuture<?> polling = myPolling;
            if (polling != null) {
                polling.cancel(false);
            }
            try {
                myConfigurable.disposeUIResources();
            }
            finally {
                Disposer.dispose(myDisposable);
            }
        }
    }

    public CompletableFuture<?> open(String configurableId) {
        ApplicationConfigurable configurable = Application.get().getExtensionPoint(ApplicationConfigurable.class)
            .findFirstSafe(candidate -> configurableId.equals(candidate.getId()));
        if (configurable == null) {
            return CompletableFuture.failedFuture(
                new LspResponseException(LspErrorCodes.REQUEST_FAILED, "There is no settings page " + configurableId)
            );
        }

        return LspUIAccess.INSTANCE.giveAsync(() -> {
            Disposable disposable = Disposable.newDisposable("LSP settings " + configurableId);
            Component component = configurable.createUIComponent(disposable);
            if (component == null) {
                Disposer.dispose(disposable);
                throw new LspResponseException(LspErrorCodes.REQUEST_FAILED, "The settings page " + configurableId + " has no UI");
            }
            configurable.reset();

            String title = configurable.getDisplayName().get();
            String id = "settings-" + myNextId.incrementAndGet();
            Page page = new Page(id, configurable, new LspUiWindow(title, component), disposable);
            myPages.put(id, page);
            page.myPolling = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(page::poll, POLL_MILLIS, POLL_MILLIS, TimeUnit.MILLISECONDS);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("windowId", id);
            result.put("title", title);
            result.put("root", page.snapshot());
            return result;
        });
    }

    public CompletableFuture<?> event(UiEventParams params) {
        Page page = findPage(params.windowId);
        String event = params.event;
        if (page == null || event == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspUIAccess.INSTANCE.giveAsync(() -> {
            page.myWindow.handleEvent(params.id, event, params.value);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("root", page.snapshot());
            return result;
        });
    }

    public CompletableFuture<?> close(UiCloseParams params) {
        String windowId = params.windowId;
        Page page = findPage(windowId);
        if (page == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspUIAccess.INSTANCE.giveAsync(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            if (params.apply && page.myConfigurable.isModified()) {
                try {
                    page.myConfigurable.apply();
                }
                catch (ConfigurationException e) {
                    // the page stays open, so the user can fix what is wrong
                    result.put("error", String.valueOf(e.getMessage()));
                    return result;
                }
            }

            myPages.remove(page.myId);
            page.close();
            result.put("closed", true);
            return result;
        });
    }

    private @Nullable Page findPage(@Nullable String windowId) {
        return windowId == null ? null : myPages.get(windowId);
    }

    @Override
    public void dispose() {
        for (Page page : myPages.values()) {
            LspUIAccess.INSTANCE.give(page::close);
        }
        myPages.clear();
    }
}
