/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.externalTool.impl.internal;

import consulo.disposer.Disposable;
import consulo.execution.ui.console.InvalidExpressionException;
import consulo.execution.ui.console.RegexpFilter;
import consulo.externalTool.impl.internal.localize.ExternalToolLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Button;
import consulo.ui.Component;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.layout.DockLayout;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.util.FormBuilder;
import consulo.ui.WidthAndHeight;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Edits a filter of the output of a tool, which is changed only when the dialog is confirmed.
 *
 * @author Yura Cangea
 */
class OutputFilterDialogDescriptor extends DialogDescriptor {
    private final FilterInfo myFilter;

    private @Nullable TextBox myNameBox;
    private @Nullable TextBox myDescriptionBox;
    private @Nullable TextBox myRegexpBox;

    OutputFilterDialogDescriptor(LocalizeValue title, FilterInfo filter) {
        super(title);
        myFilter = filter;
    }

    @Override
    public String getHelpId() {
        return "reference.settings.ide.settings.external.tools.output.filters.add.filter";
    }

    @Override
    public String getDimensionServiceKey() {
        return "#consulo.externalTool.impl.internal.FilterDialog";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(36, 14);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox nameBox = TextBox.create(myFilter.getName());
        myNameBox = nameBox;
        TextBox descriptionBox = TextBox.create(myFilter.getDescription());
        myDescriptionBox = descriptionBox;
        TextBox regexpBox = TextBox.create(myFilter.getRegExp());
        myRegexpBox = regexpBox;

        Button insertMacroButton = Button.create(ExternalToolLocalize.toolsInsertMacroButton());
        insertMacroButton.addClickListener(event -> showMacros(insertMacroButton, regexpBox));

        DockLayout regexpLayout = DockLayout.create(Space.MEDIUM);
        regexpLayout.center(regexpBox);
        regexpLayout.right(insertMacroButton);

        return FormBuilder.create()
            .addLabeled(ExternalToolLocalize.toolsFiltersAddNameLabel(), nameBox)
            .addLabeled(ExternalToolLocalize.toolsFiltersAddDescriptionLabel(), descriptionBox)
            .addLabeled(ExternalToolLocalize.toolsFiltersAddRegexLabel(), regexpLayout)
            .build();
    }

    @RequiredUIAccess
    private static void showMacros(Button button, TextBox regexpBox) {
        JBPopupFactory.getInstance().createListPopup(new BaseListPopupStep<>(null, List.of(RegexpFilter.getMacrosName())) {
            @Override
            public PopupStep<?> onChosen(String macro, boolean finalChoice) {
                return doFinalStep(() -> {
                    // every macro can be used once
                    if (!StringUtil.notNullize(regexpBox.getValue()).contains(macro)) {
                        regexpBox.replaceSelection(macro);
                    }
                    regexpBox.focus();
                });
            }
        }).showBy(button, null);
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        return myRegexpBox;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        TextBox nameBox = myNameBox;
        TextBox descriptionBox = myDescriptionBox;
        TextBox regexpBox = myRegexpBox;
        if (!(action instanceof DialogOkAction) || nameBox == null || descriptionBox == null || regexpBox == null) {
            return true;
        }

        String name = StringUtil.notNullize(nameBox.getValue());
        String regexp = StringUtil.notNullize(regexpBox.getValue());
        if (name.isEmpty()) {
            showError(ExternalToolLocalize.toolsFiltersAddNameRequiredError(), CommonLocalize.titleError(), nameBox);
            return false;
        }
        if (regexp.isEmpty()) {
            showError(ExternalToolLocalize.toolsFiltersAddRegexRequiredError(), CommonLocalize.titleError(), regexpBox);
            return false;
        }

        try {
            RegexpFilter.validate(regexp);
        }
        catch (InvalidExpressionException e) {
            showError(
                LocalizeValue.of(StringUtil.notNullize(e.getMessage())),
                ExternalToolLocalize.toolsFiltersAddRegexInvalidTitle(),
                regexpBox
            );
            return false;
        }

        myFilter.setName(name);
        myFilter.setDescription(descriptionBox.getValue());
        myFilter.setRegExp(regexp);
        return true;
    }

    @RequiredUIAccess
    private static void showError(LocalizeValue message, LocalizeValue title, Component component) {
        MessageBoxes.okError(message).title(title).showAsync(component);
    }
}
