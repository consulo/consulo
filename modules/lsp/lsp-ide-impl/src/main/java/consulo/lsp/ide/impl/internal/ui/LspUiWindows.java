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
package consulo.lsp.ide.impl.internal.ui;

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
import consulo.lsp.ui.impl.internal.LspWindow;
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
 * The unified windows a client has open, each in an editor tab which draws the component tree {@link LspUiWindow} tells
 * of it. There are two kinds: a settings page the client asks for ({@code consulo/ui/open}), which the client closes with
 * OK or Cancel of its own, and a window the server shows, such as a dialog ({@code consulo/ui/show}), whose buttons are
 * part of its content. What changes in a window without the user - an action enabled, a node loaded, a path picked in a
 * dialog of the client - goes to the client as {@code consulo/ui/update}, and a window the server closes as
 * {@code consulo/ui/closed}.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class LspUiWindows implements Disposable {
    private static final Logger LOG = Logger.getInstance(LspUiWindows.class);

    private static final Key<LspUiWindows> KEY = Key.create(LspUiWindows.class);

    private static final long POLL_MILLIS = 300;

    private final LspRequestContext myContext;
    private final Map<String, Entry> myEntries = new ConcurrentHashMap<>();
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

    /**
     * @param configurable the settings page, or null for a window the server shows
     * @param disposable   what goes with the window, or null when its owner disposes it
     */
    private final class Entry {
        private final String myId;
        private final LspUiWindow myWindow;
        private final @Nullable Configurable myConfigurable;
        private final @Nullable Disposable myDisposable;

        private volatile @Nullable String myLastState;
        private volatile @Nullable ScheduledFuture<?> myPolling;

        private Entry(String id, LspUiWindow window, @Nullable Configurable configurable, @Nullable Disposable disposable) {
            myId = id;
            myWindow = window;
            myConfigurable = configurable;
            myDisposable = disposable;
        }

        @RequiredUIAccess
        private Map<String, Object> snapshot() {
            Map<String, Object> root = myWindow.serialize();
            myLastState = myGson.toJson(root);
            return root;
        }

        @RequiredUIAccess
        private Map<String, Object> describe() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("windowId", myId);
            result.put("title", myWindow.getWindow().getTitle());
            // a settings page has no buttons of its own, the client adds OK and Cancel
            result.put("footer", myConfigurable != null);
            LspWindow window = myWindow.getWindow();
            if (window.getWidth() > 0 && window.getHeight() > 0) {
                result.put("width", window.getWidth());
                result.put("height", window.getHeight());
            }
            result.put("root", snapshot());
            return result;
        }

        private void startPolling() {
            myPolling = AppExecutorUtil.getAppScheduledExecutorService()
                .scheduleWithFixedDelay(this::poll, POLL_MILLIS, POLL_MILLIS, TimeUnit.MILLISECONDS);
        }

        private void poll() {
            LspUIAccess.INSTANCE.giveAsync(() -> {
                if (!myEntries.containsKey(myId)) {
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
                    LOG.warn("Window " + myId + " cannot be told", error);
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
        private void release() {
            ScheduledFuture<?> polling = myPolling;
            if (polling != null) {
                polling.cancel(false);
            }
            try {
                if (myConfigurable != null) {
                    myConfigurable.disposeUIResources();
                }
            }
            finally {
                if (myDisposable != null) {
                    Disposer.dispose(myDisposable);
                }
            }
        }
    }

    /**
     * Opens a settings page in the client.
     */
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
            Entry entry = new Entry(nextId(), new LspUiWindow(title, component), configurable, disposable);
            myEntries.put(entry.myId, entry);
            entry.startPolling();
            return entry.describe();
        });
    }

    /**
     * Shows a window of the server, such as a dialog, in the client.
     */
    @RequiredUIAccess
    public void show(LspWindow window) {
        Entry entry = new Entry(nextId(), new LspUiWindow(window), null, null);
        myEntries.put(entry.myId, entry);
        entry.startPolling();
        myContext.notify("consulo/ui/show", entry.describe());
    }

    /**
     * The server closed a window it showed.
     */
    @RequiredUIAccess
    public void closed(LspWindow window) {
        for (Entry entry : myEntries.values()) {
            if (entry.myWindow.getWindow() == window && myEntries.remove(entry.myId, entry)) {
                entry.release();
                myContext.notify("consulo/ui/closed", Map.of("windowId", entry.myId));
            }
        }
    }

    public CompletableFuture<?> event(UiEventParams params) {
        Entry entry = findEntry(params.windowId);
        String event = params.event;
        if (entry == null || event == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspUIAccess.INSTANCE.giveAsync(() -> {
            entry.myWindow.handleEvent(params.id, event, params.value);
            Map<String, Object> result = new LinkedHashMap<>();
            // the event may have closed the window, a dialog by its OK button
            if (myEntries.containsKey(entry.myId)) {
                result.put("root", entry.snapshot());
            }
            return result;
        });
    }

    /**
     * The client closes a window: a settings page with OK or Cancel, any window with the close button of its tab.
     */
    public CompletableFuture<?> close(UiCloseParams params) {
        Entry entry = findEntry(params.windowId);
        if (entry == null) {
            return CompletableFuture.completedFuture(null);
        }

        return LspUIAccess.INSTANCE.giveAsync(() -> {
            Map<String, Object> result = new LinkedHashMap<>();
            Configurable configurable = entry.myConfigurable;
            if (configurable == null) {
                myEntries.remove(entry.myId);
                // the window learns it the way a click on the cross of a window tells it, a dialog answers with cancel
                entry.myWindow.getWindow().requestClose();
                entry.release();
                result.put("closed", true);
                return result;
            }

            if (params.apply && configurable.isModified()) {
                try {
                    configurable.apply();
                }
                catch (ConfigurationException e) {
                    // the page stays open, so the user can fix what is wrong
                    result.put("error", String.valueOf(e.getMessage()));
                    return result;
                }
            }

            myEntries.remove(entry.myId);
            entry.release();
            result.put("closed", true);
            return result;
        });
    }

    private String nextId() {
        return "window-" + myNextId.incrementAndGet();
    }

    private @Nullable Entry findEntry(@Nullable String windowId) {
        return windowId == null ? null : myEntries.get(windowId);
    }

    @Override
    public void dispose() {
        for (Entry entry : myEntries.values()) {
            LspUIAccess.INSTANCE.give(() -> {
                LspWindow window = entry.myWindow.getWindow();
                if (entry.myConfigurable == null && !window.isClosed()) {
                    // the client is gone, a dialog of it answers with cancel
                    window.requestClose();
                }
                entry.release();
            });
        }
        myEntries.clear();
    }
}
