/*
 * Copyright 2013-2020 consulo.io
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
package consulo.desktop.awt.tipOfDay;

import consulo.annotation.component.ServiceImpl;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.ide.tipOfDay.TipOfDayManager;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import jakarta.inject.Singleton;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * @author VISTALL
 * @since 2020-06-23
 */
@Singleton
@ServiceImpl
public class DesktopTipOfDayManager implements TipOfDayManager {
    private AtomicBoolean myAlreadyShow = new AtomicBoolean();

    private boolean isEnabled() {
        return false;
    }

    @Override
    public void scheduleShow(UIAccess uiAccess, Project project) {
        if (!isEnabled()) {
            return;
        }

        if (myAlreadyShow.compareAndSet(false, true)) {
            Future<?> future = AppExecutorUtil.getAppScheduledExecutorService().schedule(() -> {
                if (project.isDisposed()) {
                    // revert state if project canceled
                    myAlreadyShow.compareAndSet(true, false);
                    return;
                }

                uiAccess.give(() -> showForProject(project, uiAccess));
            }, 5, TimeUnit.SECONDS);

            Disposer.register(project, () -> {
                if (!future.isDone()) {
                    // task not done - it's mean, it was canceled before - reset state
                    myAlreadyShow.compareAndSet(true, false);
                    future.cancel(false);
                }
            });
        }
    }

    @Override
    @RequiredUIAccess
    public void showAsync() {
        if (!isEnabled()) {
            return;
        }

        new TipDialog().showAsync();
    }

    /**
     * The tip came with the project, so it leaves with it - the frame of a closed project can stay on screen for
     * the welcome project, and a tip left over in it would outlive what it was shown for.
     */
    @RequiredUIAccess
    private void showForProject(Project project, UIAccess uiAccess) {
        if (project.isDisposed()) {
            return;
        }

        TipDialog dialog = new TipDialog();

        Disposable closeWithProject = () -> uiAccess.give(() -> dialog.close(DialogWrapper.CANCEL_EXIT_CODE));
        Disposer.register(project, closeWithProject);
        Disposer.register(dialog.getDisposable(), () -> Disposer.dispose(closeWithProject));

        dialog.showAsync();
    }
}
