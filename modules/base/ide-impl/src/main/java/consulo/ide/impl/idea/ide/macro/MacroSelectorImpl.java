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
package consulo.ide.impl.idea.ide.macro;

import consulo.annotation.component.ServiceImpl;
import consulo.dataContext.DataContext;
import consulo.module.Module;
import consulo.pathMacro.Macro;
import consulo.pathMacro.MacroManager;
import consulo.pathMacro.MacroSelector;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogService;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * @author VISTALL
 * @since 10-Apr-22
 */
@Singleton
@ServiceImpl
public class MacroSelectorImpl implements MacroSelector {
    private final DialogService myDialogService;
    private final MacroManager myMacroManager;

    @Inject
    public MacroSelectorImpl(DialogService dialogService, MacroManager macroManager) {
        myDialogService = dialogService;
        myMacroManager = macroManager;
    }

    @RequiredUIAccess
    @Override
    public void select(@Nullable Project project, @Nullable Module module, @RequiredUIAccess Consumer<Macro> macroConsumer) {
        myMacroManager.cacheMacrosPreview(DataContext.builder().add(Project.KEY, project).add(Module.KEY, module).build());

        MacrosDialogDescriptor descriptor = new MacrosDialogDescriptor();
        Dialog dialog = myDialogService.build(descriptor);
        descriptor.setDialog(dialog);
        dialog.showAsync().whenComplete((value, error) -> {
            Macro macro = descriptor.getSelectedMacro();
            if (error == null && macro != null) {
                macroConsumer.accept(macro);
            }
        });
    }
}
