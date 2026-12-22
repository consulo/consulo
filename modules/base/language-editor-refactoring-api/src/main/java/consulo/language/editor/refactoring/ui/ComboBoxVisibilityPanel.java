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
package consulo.language.editor.refactoring.ui;

import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.VisibilityPanelBase;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author Konstantin Bulenkov
 */
public class ComboBoxVisibilityPanel<V> extends VisibilityPanelBase<V> {
    private final MutableFlatDataModel<V> myModel;
    protected final ComboBox<V> myComboBox;
    private final Component myComponent;
    private final Map<V, LocalizeValue> myNamesMap = new HashMap<>();

    @RequiredUIAccess
    public ComboBoxVisibilityPanel(LocalizeValue label, V[] options, LocalizeValue[] presentableNames) {
        List<V> items = new ArrayList<>(options.length);
        for (int i = 0; i < options.length; i++) {
            items.add(options[i]);
            myNamesMap.put(options[i], presentableNames[i]);
        }

        myModel = FlatDataModel.of(items);
        myComboBox = ComboBox.create(myModel);
        myComboBox.setTextRenderer(this::getPresentableName);
        myComboBox.addValueListener(event -> myEventDispatcher.getMulticaster().visibilityChanged(this));
        Label labelComponent = Label.create(label);
        labelComponent.setTarget(myComboBox);
        DockLayout layout = DockLayout.create();
        layout.top(labelComponent);
        layout.center(myComboBox);
        myComponent = layout;
    }

    @RequiredUIAccess
    public ComboBoxVisibilityPanel(LocalizeValue label, V[] options) {
        this(label, options, getObjectNames(options));
    }

    @RequiredUIAccess
    public ComboBoxVisibilityPanel(V[] options) {
        this(RefactoringLocalize.visibilityComboTitle(), options);
    }

    @RequiredUIAccess
    public ComboBoxVisibilityPanel(V[] options, LocalizeValue[] presentableNames) {
        this(RefactoringLocalize.visibilityComboTitle(), options, presentableNames);
    }

    private static LocalizeValue[] getObjectNames(Object[] options) {
        LocalizeValue[] names = new LocalizeValue[options.length];
        for (int i = 0; i < options.length; i++) {
            names[i] = LocalizeValue.of(options[i].toString());
        }
        return names;
    }

    protected LocalizeValue getPresentableName(@Nullable V value) {
        if (value == null) {
            return LocalizeValue.empty();
        }
        return myNamesMap.getOrDefault(value, LocalizeValue.of(value.toString()));
    }

    @RequiredUIAccess
    protected void addOption(int index, V option, LocalizeValue presentableName, boolean select) {
        myNamesMap.put(option, presentableName);
        myModel.add(option, index);

        if (select) {
            myComboBox.setValue(option);
        }
    }

    @RequiredUIAccess
    protected void addOption(V option) {
        addOption(myModel.getSize(), option, LocalizeValue.of(option.toString()), false);
    }

    public ComboBox<V> getComboBox() {
        return myComboBox;
    }

    @Override
    public Component getComponent() {
        return myComponent;
    }

    @Override
    public @Nullable V getVisibility() {
        return myComboBox.getValue();
    }

    @Override
    @RequiredUIAccess
    public void setVisibility(V visibility) {
        myComboBox.setValue(visibility);
    }
}
