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

import consulo.application.impl.internal.ReadMostlyRWLock;
import consulo.application.impl.internal.UnifiedApplication;
import consulo.application.internal.StartupProgress;
import consulo.component.internal.ComponentBinding;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.ref.SimpleReference;

import java.util.function.BooleanSupplier;

/**
 * The application of the language server frontend: everything that has to run on a UI thread runs on
 * {@link LspUIAccess}.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspApplicationImpl extends UnifiedApplication {
    public LspApplicationImpl(ComponentBinding componentBinding, SimpleReference<? extends StartupProgress> splashRef) {
        super(componentBinding, splashRef);
        myLock = new ReadMostlyRWLock(null);
    }

    @Override
    public void invokeLater(Runnable runnable) {
        invokeLater(runnable, () -> false);
    }

    @Override
    public void invokeLater(Runnable runnable, BooleanSupplier expired) {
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
    public boolean isHeadlessEnvironment() {
        return true;
    }

    @Override
    public void exit() {
        exit(false, true);
    }

    @Override
    public void exit(boolean force, boolean exitConfirmed) {
        try {
            saveSettings();
        }
        catch (Throwable e) {
            LOG.warn(e);
        }
        System.exit(0);
    }
}
