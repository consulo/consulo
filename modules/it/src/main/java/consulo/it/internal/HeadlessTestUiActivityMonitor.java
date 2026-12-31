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
package consulo.it.internal;

import consulo.annotation.component.ServiceImpl;
import consulo.component.ComponentManager;
import consulo.ui.ModalityState;
import consulo.ui.ex.UiActivity;
import consulo.ui.ex.UiActivityMonitor;
import consulo.component.util.BusyObject;
import jakarta.inject.Singleton;

/**
 * Nothing is busy without a frame, a tool window can be activated all the same.
 *
 * @author VISTALL
 * @since 2027-01-01
 */
@Singleton
@ServiceImpl
public class HeadlessTestUiActivityMonitor extends UiActivityMonitor {
    @Override
    public BusyObject getBusy(ComponentManager project, UiActivity... toWatch) {
        return new BusyObject.Impl.Simple();
    }

    @Override
    public BusyObject getBusy(UiActivity... toWatch) {
        return new BusyObject.Impl.Simple();
    }

    @Override
    public void addActivity(ComponentManager project, UiActivity activity) {
    }

    @Override
    public void addActivity(ComponentManager project, UiActivity activity, ModalityState effectiveModalityState) {
    }

    @Override
    public void addActivity(UiActivity activity) {
    }

    @Override
    public void addActivity(UiActivity activity, ModalityState effectiveModalityState) {
    }

    @Override
    public void removeActivity(ComponentManager project, UiActivity activity) {
    }

    @Override
    public void removeActivity(UiActivity activity) {
    }

    @Override
    public void clear() {
    }

    @Override
    public void setActive(boolean active) {
    }
}
