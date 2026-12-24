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
package consulo.lsp.ui.impl.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.application.SideEffectGuard;
import consulo.application.impl.internal.UnifiedApplication;
import consulo.application.internal.StartupProgress;
import consulo.component.internal.ComponentBinding;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.ref.SimpleReference;

import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * The application of the language server frontend: everything that has to run on a UI thread runs on
 * {@link LspUIAccess}.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspApplicationImpl extends UnifiedApplication {
    private static final long SAVE_TIMEOUT_SECONDS = 10;

    public LspApplicationImpl(ComponentBinding componentBinding, SimpleReference<? extends StartupProgress> splashRef) {
        super(componentBinding, splashRef);
    }

    @Override
    public int getProfiles() {
        return super.getProfiles() | ComponentProfiles.LSP;
    }

    @Override
    public void invokeLater(Runnable runnable) {
        invokeLater(runnable, () -> false);
    }

    @Override
    public void invokeLater(Runnable runnable, BooleanSupplier expired) {
        SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.INVOKE_LATER);
        LspUIAccess.INSTANCE.giveAsync(() -> {
            if (!expired.getAsBoolean()) {
                runnable.run();
            }
            return Boolean.TRUE;
        }).whenComplete((result, error) -> {
            if (error != null && !(error instanceof ControlFlowException)) {
                LOG.error("UI task failed", error);
            }
        });
    }

    @Override
    public void invokeLater(Runnable runnable, ModalityState state) {
        invokeLater(runnable);
    }

    @Override
    public void invokeLater(Runnable runnable, ModalityState state, BooleanSupplier expired) {
        invokeLater(runnable, expired);
    }

    @Override
    public UIAccess getLastUIAccess() {
        return LspUIAccess.INSTANCE;
    }

    @Override
    public void exit() {
        exit(false, true);
    }

    @Override
    public void exit(boolean force, boolean exitConfirmed) {
        // not on the calling thread: that is the UI thread, and the shutdown hooks (the indexes) wait for read access,
        // which a background write action can hold while it waits for the UI thread to deliver its events - the UI
        // thread has to keep running until the process is gone
        Thread exit = new Thread(this::saveAndExit, "LSP server exit");
        exit.start();
    }

    /**
     * The documents are not saved: the text of the client is the client's to save.
     */
    private void saveAndExit() {
        try {
            saveProjectsAndSettings(LspUIAccess.INSTANCE).get(SAVE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        catch (Throwable e) {
            LOG.warn("The projects were not saved", e);
        }
        System.exit(0);
    }
}
