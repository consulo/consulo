/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.remoteServer.impl.internal.util;

import consulo.disposer.Disposable;
import consulo.ui.ModalityState;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public abstract class DelayedRunner implements Disposable {
    private static final int CHANGES_CHECK_TIME = 500;
    private static final int RUN_DELAY_TIME = 2000;

    private static final int NO_CHANGES = -1;

    private final UIAccess myUIAccess;

    private volatile boolean myDisposed;
    private volatile @Nullable Future<?> myNextCheck;

    private int myChangesPastTime = NO_CHANGES;

    /**
     * Call {@link DelayedRunner#queueChangesCheck()} to start the runner
     */
    public DelayedRunner(UIAccess uiAccess) {
        myUIAccess = uiAccess;
    }

    public void queueChangesCheck() {
        if (myDisposed) {
            return;
        }

        myNextCheck = myUIAccess.getScheduler().schedule(
            () -> {
                if (myDisposed) {
                    return;
                }
                try {
                    checkChanges();
                }
                finally {
                    queueChangesCheck();
                }
            },
            ModalityState.any(),
            CHANGES_CHECK_TIME,
            TimeUnit.MILLISECONDS
        );
    }

    @RequiredUIAccess
    private void checkChanges() {
        if (wasChanged()) {
            myChangesPastTime = 0;
        }
        else if (myChangesPastTime != NO_CHANGES) {
            myChangesPastTime += CHANGES_CHECK_TIME;
            if (myChangesPastTime >= RUN_DELAY_TIME) {
                myChangesPastTime = NO_CHANGES;
                run();
            }
        }
    }

    @Override
    public void dispose() {
        myDisposed = true;
        Future<?> nextCheck = myNextCheck;
        if (nextCheck != null) {
            nextCheck.cancel(false);
        }
    }

    @RequiredUIAccess
    protected abstract boolean wasChanged();

    @RequiredUIAccess
    protected abstract void run();
}
