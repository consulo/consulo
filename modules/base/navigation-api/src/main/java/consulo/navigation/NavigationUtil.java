/*
 * Copyright 2013-2022 consulo.io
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
package consulo.navigation;

import org.jspecify.annotations.Nullable;
import consulo.component.ComponentManager;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolder;

import java.util.concurrent.CompletableFuture;

/**
 * @author VISTALL
 * @since 26-Apr-22
 */
public class NavigationUtil {
    public static final Key<Boolean> USE_CURRENT_WINDOW = Key.create("OpenFile.searchForOpen");

    public static void navigate(@Nullable ComponentManager project, NavigationItem item, boolean requestFocus, boolean useCurrentWindow) {
        if (item instanceof UserDataHolder) {
            ((UserDataHolder) item).putUserData(USE_CURRENT_WINDOW, useCurrentWindow);
        }
        CompletableFuture<NavigationResult> future = NavigationRunner.navigate(project, item, requestFocus);
        if (item instanceof UserDataHolder) {
            // the key is read by a later step of the navigation
            future.whenComplete((result, error) -> ((UserDataHolder) item).putUserData(USE_CURRENT_WINDOW, null));
        }
    }
}
