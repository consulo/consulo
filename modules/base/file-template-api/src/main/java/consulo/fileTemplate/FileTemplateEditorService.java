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
package consulo.fileTemplate;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Lets the user change a single template, without the settings page of all of them.
 *
 * @author VISTALL
 * @since 2026-12-28
 */
@ServiceAPI(ComponentScope.PROJECT)
public interface FileTemplateEditorService {
    /**
     * Shows the text and the options of the template in a dialog.
     *
     * @param template one of the templates of {@link FileTemplateManager}, it is changed only when the user confirms
     * @param parent   the component the dialog is opened from
     * @return completed once the change is stored, completed exceptionally when the user cancels
     */
    @RequiredUIAccess
    CompletableFuture<?> editAsync(FileTemplate template, @Nullable Component parent);
}
