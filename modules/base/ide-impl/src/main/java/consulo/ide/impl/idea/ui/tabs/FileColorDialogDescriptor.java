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

package consulo.ide.impl.idea.ui.tabs;

import consulo.content.internal.scope.CustomScopesProviderEx;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.FileColorManager;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ColorBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.util.ColorValueUtil;
import consulo.ui.util.FormBuilder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Asks for a scope and the color of its files.
 *
 * @author spleaner
 * @author Konstantin Bulenkov
 */
class FileColorDialogDescriptor extends DialogDescriptor {
    /**
     * Stands for a color which has no name, no color is called so.
     */
    private static final String CUSTOM_COLOR = "";

    private final Project myProject;
    private final FileColorManager myManager;
    private final @Nullable FileColorConfiguration myEdited;

    private @Nullable NamedScope myScope;
    private String myColorName;
    private @Nullable ColorValue myCustomColor;

    /**
     * @param edited keeps its scope and gets another color, {@code null} for a new configuration
     */
    FileColorDialogDescriptor(Project project, FileColorManager manager, @Nullable FileColorConfiguration edited) {
        super(edited == null ? IdeLocalize.fileColorsDialogAddTitle() : IdeLocalize.fileColorsDialogEditTitle());
        myProject = project;
        myManager = manager;
        myEdited = edited;

        if (edited == null) {
            myColorName = manager.getColorNames().iterator().next();
        }
        else {
            boolean named = manager.getColorNames().contains(edited.getColorName());
            myColorName = named ? edited.getColorName() : CUSTOM_COLOR;
            myCustomColor = named ? null : manager.getColorValue(edited.getColorName());
        }
    }

    private List<NamedScope> collectScopes() {
        List<NamedScope> scopes = new ArrayList<>();
        for (NamedScopesHolder holder : NamedScopeManager.getAllNamedScopeHolders(myProject)) {
            Collections.addAll(scopes, holder.getScopes());
        }
        CustomScopesProviderEx.filterNoSettingsScopes(myProject, scopes);
        return scopes;
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(26, 16);
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        FormBuilder form = FormBuilder.create();

        if (myEdited == null) {
            ComboBox<NamedScope> scopeBox = ComboBox.create(collectScopes());
            scopeBox.setTextRenderer(scope -> scope == null ? LocalizeValue.empty() : scope.getPresentableName());
            scopeBox.addValueListener(event -> {
                myScope = event.getValue();
                updateOkButtonState();
            });
            scopeBox.selectFirst();
            myScope = scopeBox.getValue();
            form.addLabeled(IdeLocalize.fileColorsDialogScope(), scopeBox);
        }

        List<String> colorNames = new ArrayList<>(myManager.getColorNames());
        colorNames.add(CUSTOM_COLOR);

        ColorBox customColorBox = ColorBox.create(myCustomColor);
        customColorBox.setEnabled(CUSTOM_COLOR.equals(myColorName));
        customColorBox.addValueListener(event -> {
            myCustomColor = event.getValue();
            updateOkButtonState();
        });

        ComboBox<String> colorBox = ComboBox.create(colorNames);
        colorBox.setRenderer((presentation, item) -> {
            String colorName = item.getValue();
            if (colorName == null) {
                return;
            }
            if (CUSTOM_COLOR.equals(colorName)) {
                presentation.append(IdeLocalize.fileColorsColorCustom());
            }
            else {
                presentation.withIcon(FileColorsConfigurable.getColorIcon(myManager.getColorValue(colorName)));
                presentation.append(FileColorManagerImpl.getAlias(colorName));
            }
        });
        colorBox.setValue(myColorName, false);
        colorBox.addValueListener(event -> {
            myColorName = Objects.requireNonNullElse(event.getValue(), CUSTOM_COLOR);
            customColorBox.setEnabled(CUSTOM_COLOR.equals(myColorName));
            updateOkButtonState();
        });

        form.addLabeled(IdeLocalize.fileColorsDialogColor(), colorBox);
        form.addLabeled(IdeLocalize.fileColorsDialogCustomColor(), customColorBox);
        return form.build();
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return (myEdited != null || myScope != null) && (!CUSTOM_COLOR.equals(myColorName) || myCustomColor != null);
    }

    /**
     * @return what was chosen, {@code null} when something is missing
     */
    @Nullable FileColorConfiguration getConfiguration() {
        String scopeName = myEdited != null ? myEdited.getScopeName() : myScope != null ? myScope.getScopeId() : null;
        String colorName = !CUSTOM_COLOR.equals(myColorName) ? myColorName
            : myCustomColor == null ? null : ColorValueUtil.toHex(myCustomColor);
        return scopeName == null || colorName == null ? null : new FileColorConfiguration(scopeName, colorName);
    }
}
