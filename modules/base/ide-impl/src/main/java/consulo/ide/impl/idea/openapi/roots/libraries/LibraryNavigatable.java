/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.ide.impl.idea.openapi.roots.libraries;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.content.library.Library;
import consulo.module.Module;
import consulo.module.content.layer.orderEntry.LibraryOrderEntry;
import consulo.module.content.ModuleRootManager;
import consulo.module.content.layer.orderEntry.OrderEntry;
import consulo.project.ui.view.internal.ProjectSettingsService;
import consulo.navigation.Navigatable;

/**
 * @author Konstantin Bulenkov
 */
public class LibraryNavigatable implements Navigatable {
  private final Module module;
  private OrderEntry element;

  public LibraryNavigatable(Library library, Module module) {
    this.module = module;
    for (OrderEntry entry : ModuleRootManager.getInstance(module).getOrderEntries()) {
      if (entry instanceof LibraryOrderEntry) {
        if (((LibraryOrderEntry)entry).getLibrary() == library) {
          element = entry;
        }
      }
    }
  }

  @Override
  public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
    return Navigatable.uiNavigation(request -> {
      ProjectSettingsService.getInstance(module.getProject()).openLibraryOrSdkSettings(element);
    });
  }

  @Override
  public NavigateOptions calcNavigateOptions() {
    return NavigateOptions.of(!module.isDisposed() && element != null, false);
  }

}
