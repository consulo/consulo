/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

import consulo.disposer.Disposable;
import consulo.ide.localize.IdeLocalize;
import consulo.pathMacro.Macro;
import consulo.pathMacro.MacroManager;
import consulo.ui.Component;
import consulo.ui.ListBox;
import consulo.ui.TextArea;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Lists the macros, with the value the selected one has now.
 */
class MacrosDialogDescriptor extends DialogDescriptor {
    private final List<Macro> myMacros;
    private @Nullable Macro mySelectedMacro;
    private @Nullable Dialog myDialog;

    MacrosDialogDescriptor() {
        super(IdeLocalize.titleMacros());
        myMacros = new ArrayList<>(MacroManager.getInstance().getMacros());
        // the ones with a slash go last
        myMacros.sort(
            Comparator.comparing((Macro macro) -> StringUtil.startsWithChar(macro.getName(), '/'))
                .thenComparing(Macro::getName, String.CASE_INSENSITIVE_ORDER)
        );
    }

    @Override
    public String getHelpId() {
        return "reference.settings.ide.settings.external.tools.macros";
    }

    @Override
    public String getDimensionServiceKey() {
        return "#consulo.ide.impl.idea.ide.macro.MacrosDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(27, 30);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        TextArea previewArea = TextArea.create();
        previewArea.setEditable(false);

        ListBox<Macro> macrosBox = ListBox.create(myMacros);
        macrosBox.setSpeedSearchConverter(Macro::getName);
        macrosBox.setRenderer((presentation, item) -> {
            Macro macro = item.getValue();
            if (macro != null) {
                presentation.append(macro.getName() + " - " + macro.getDescription().get());
            }
        });
        macrosBox.addValueListener(event -> {
            Macro macro = event.getValue();
            mySelectedMacro = macro;
            previewArea.setValue(getPreview(macro));
            updateOkButtonState();
        });
        macrosBox.addDoubleClickListener(event -> {
            Dialog dialog = myDialog;
            if (dialog != null && mySelectedMacro != null) {
                dialog.doOkAction(getOkValue());
            }
        });
        if (!myMacros.isEmpty()) {
            // a frontend may not tell about the change while the list is not shown yet
            mySelectedMacro = myMacros.getFirst();
            macrosBox.setValueByIndex(0);
            previewArea.setValue(getPreview(mySelectedMacro));
        }

        TwoComponentSplitLayout root = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        root.setFirstComponent(LabeledLayout.create(
            IdeLocalize.labelMacros(),
            ScrollableLayout.create(macrosBox),
            LabeledLayoutStyle.NO_INDENT
        ));
        root.setSecondComponent(LabeledLayout.create(IdeLocalize.labelMacroPreview(), previewArea, LabeledLayoutStyle.NO_INDENT));
        root.setProportion(75);
        return root;
    }

    private static String getPreview(@Nullable Macro macro) {
        return macro == null ? "" : StringUtil.notNullize(macro.preview());
    }

    /**
     * The dialog this one is shown in, for a double click to confirm it.
     */
    void setDialog(Dialog dialog) {
        myDialog = dialog;
    }

    @Override
    protected DialogOkAction createOkAction() {
        return new DialogOkAction(IdeLocalize.buttonInsert());
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return mySelectedMacro != null;
    }

    @Nullable Macro getSelectedMacro() {
        return mySelectedMacro;
    }
}
