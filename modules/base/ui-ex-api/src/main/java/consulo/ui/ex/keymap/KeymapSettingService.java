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
package consulo.ui.ex.keymap;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.component.ComponentManager;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Opens the settings where the shortcuts of the actions are assigned.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface KeymapSettingService {
    static KeymapSettingService getInstance() {
        return Application.get().getInstance(KeymapSettingService.class);
    }

    /**
     * Opens the settings of the keymap with the action selected, ready for a shortcut to be assigned to it.
     *
     * @param project  the project the settings are opened for, may be {@code null}
     * @param actionId the action to select, the page is just opened when it knows no such action
     * @return a future which is done once the settings are closed
     */
    @RequiredUIAccess
    CompletableFuture<?> showAndSelect(@Nullable ComponentManager project, String actionId);
}
