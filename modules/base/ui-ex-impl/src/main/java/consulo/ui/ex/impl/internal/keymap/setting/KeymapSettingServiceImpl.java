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
package consulo.ui.ex.impl.internal.keymap.setting;

import consulo.annotation.component.ServiceImpl;
import consulo.component.ComponentManager;
import consulo.configurable.internal.ShowConfigurableService;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.keymap.KeymapSettingService;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@Singleton
@ServiceImpl
public class KeymapSettingServiceImpl implements KeymapSettingService {
    private final Provider<ShowConfigurableService> myShowConfigurableService;

    @Inject
    public KeymapSettingServiceImpl(Provider<ShowConfigurableService> showConfigurableService) {
        myShowConfigurableService = showConfigurableService;
    }

    @RequiredUIAccess
    @Override
    public CompletableFuture<?> showAndSelect(@Nullable ComponentManager project, String actionId) {
        return myShowConfigurableService.get()
            .showAndSelect((Project) project, KeymapPanel.class, panel -> panel.selectAction(actionId));
    }
}
