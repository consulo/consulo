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
package consulo.language.editor.todo.impl.internal.configurable;

import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.ui.ColorAndFontDescription;
import consulo.colorScheme.ui.ColorAndFontDescriptionPanel;
import consulo.colorScheme.ui.TextAttributesDescription;
import consulo.disposer.Disposable;
import consulo.language.editor.todo.TodoAttributesUtil;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.psi.search.TodoAttributes;
import consulo.language.psi.search.TodoPattern;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.image.Image;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Edits a pattern, which is changed only when the dialog is confirmed.
 *
 * @author Vladimir Kondratyev
 */
class TodoPatternDialogDescriptor extends DialogDescriptor {
    private class UI {
        private final TextBox myPatternBox;
        private final ComboBox<Image> myIconBox;
        private final CheckBox myCaseSensitiveBox;
        private final CheckBox myUseDefaultColorsBox;
        private final ColorAndFontDescription myColors;
        private final ColorAndFontDescriptionPanel myColorsPanel;
        private final VerticalLayout myRootLayout;

        @RequiredUIAccess
        private UI() {
            TodoAttributes attributes = myPattern.getAttributes();

            myPatternBox = TextBox.create(myPattern.getPatternString());

            myIconBox = ComboBox.create(List.of(
                PlatformIconGroup.generalTododefault(),
                PlatformIconGroup.generalTodoquestion(),
                PlatformIconGroup.generalTodoimportant()
            ));
            myIconBox.setRenderer((presentation, item) -> presentation.withIcon(item.getValue()));
            myIconBox.setValue(attributes.getIcon());

            myCaseSensitiveBox = CheckBox.create(LanguageTodoLocalize.checkboxCaseSensitive(), myPattern.isCaseSensitive());
            myUseDefaultColorsBox =
                CheckBox.create(LanguageTodoLocalize.checkboxTodoUseDefaultColors(), !attributes.shouldUseCustomTodoColor());

            myColors = new TextAttributesDescription(
                LocalizeValue.empty(),
                LocalizeValue.empty(),
                TodoAttributesUtil.getTextAttributes(attributes),
                null,
                EditorColorsManager.getInstance().getGlobalScheme(),
                null,
                null
            ) {
                @Override
                public void apply(EditorColorsScheme scheme) {
                }

                @Override
                public boolean isErrorStripeEnabled() {
                    return true;
                }
            };
            myColorsPanel = new ColorAndFontDescriptionPanel();
            updateColors();
            myUseDefaultColorsBox.addValueListener(event -> updateColors());

            myRootLayout = VerticalLayout.create(Space.MEDIUM);
            myRootLayout.add(
                FormBuilder.create()
                    .addLabeled(LanguageTodoLocalize.labelTodoPattern(), myPatternBox)
                    .addLabeled(LanguageTodoLocalize.labelTodoIcon(), myIconBox)
                    .build()
            );
            myRootLayout.add(myCaseSensitiveBox);
            myRootLayout.add(myUseDefaultColorsBox);
            myRootLayout.add(myColorsPanel.getUIComponent());
        }

        @RequiredUIAccess
        private void updateColors() {
            if (myUseDefaultColorsBox.getValueOrError()) {
                myColorsPanel.resetDefault();
            }
            else {
                myColorsPanel.reset(myColors);
            }
        }

        @RequiredUIAccess
        private void apply() {
            myPattern.setPatternString(StringUtil.notNullize(myPatternBox.getValue()).trim());
            myPattern.setCaseSensitive(myCaseSensitiveBox.getValueOrError());

            TodoAttributes attributes = myPattern.getAttributes();
            attributes.setIcon(myIconBox.getValueOrError());
            boolean customColors = !myUseDefaultColorsBox.getValueOrError();
            attributes.setUseCustomTodoColor(customColors, TodoAttributesUtil.getDefaultColorSchemeTextAttributes());
            if (customColors) {
                myColorsPanel.apply(myColors, null);
            }
        }
    }

    private final TodoPattern myPattern;
    private @Nullable UI myUI;

    TodoPatternDialogDescriptor(LocalizeValue title, TodoPattern pattern) {
        super(title);
        myPattern = pattern;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(27, 31);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        UI ui = new UI();
        myUI = ui;
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public @Nullable Component getPreferredFocusedComponent() {
        UI ui = myUI;
        return ui == null ? null : ui.myPatternBox;
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        UI ui = myUI;
        if (action instanceof DialogOkAction && ui != null) {
            ui.apply();
        }
        return true;
    }
}
