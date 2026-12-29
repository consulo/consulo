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
package consulo.versionControlSystem.versionBrowser.ui;

import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.ValueComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.ChangeBrowserSettings;
import consulo.versionControlSystem.versionBrowser.ChangesBrowserSettingsEditor;

/**
 * The criteria all version control systems have: the period and the numbers of the changes. A system with more of them
 * adds its own with {@link #addField} and shows them beside {@link #getStandardComponent()}.
 */
public abstract class StandardVersionFilterComponent<T extends ChangeBrowserSettings> implements ChangesBrowserSettingsEditor<T> {
    private final LocalizeValue myChangeNumberTitle;

    private final DateFilterComponent myDateFilter;
    private final CheckBox myUseNumAfterFilter;
    private final TextBox myNumAfter = TextBox.create();
    private final CheckBox myUseNumBeforeFilter;
    private final TextBox myNumBefore = TextBox.create();

    private final FilterFields myFields = new FilterFields();
    private final Component myNumberComponent;
    private final Component myStandardComponent;

    private T mySettings;

    @RequiredUIAccess
    protected StandardVersionFilterComponent(boolean showDateFilter) {
        this(showDateFilter, VcsLocalize.borderChangesFilterChangeNumberFilter());
    }

    /**
     * @param changeNumberTitle what the number of a change is called
     */
    @RequiredUIAccess
    protected StandardVersionFilterComponent(boolean showDateFilter, LocalizeValue changeNumberTitle) {
        myChangeNumberTitle = changeNumberTitle;
        myDateFilter = new DateFilterComponent();
        myDateFilter.getComponent().setVisible(showDateFilter);

        myUseNumAfterFilter = CheckBox.create(VcsLocalize.checkboxShowChangesAfterNum());
        myUseNumBeforeFilter = CheckBox.create(VcsLocalize.checkboxShowChangesBeforeNum());
        addField(myUseNumAfterFilter, myNumAfter);
        addField(myUseNumBeforeFilter, myNumBefore);

        myNumberComponent = LabeledLayout.create(
            changeNumberTitle,
            FormBuilder.create()
                .addLabeled(myUseNumAfterFilter, myNumAfter)
                .addLabeled(myUseNumBeforeFilter, myNumBefore)
                .build()
        );

        VerticalLayout layout = VerticalLayout.create(Space.MEDIUM);
        layout.add(myDateFilter.getComponent());
        layout.add(myNumberComponent);
        myStandardComponent = layout;
    }

    protected final Component getStandardComponent() {
        return myStandardComponent;
    }

    /**
     * Adds a criterion: the field is enabled as long as the box is checked, and a change of any of the two is reported.
     */
    @RequiredUIAccess
    protected final <V> void addField(CheckBox checkBox, ValueComponent<V> field) {
        myFields.add(checkBox, field);
    }

    @RequiredUIAccess
    protected final void disableVersionNumbers() {
        myNumberComponent.setVisible(false);
    }

    /**
     * Shows the settings.
     */
    @RequiredUIAccess
    protected void initValues(T settings) {
        myUseNumBeforeFilter.setValue(settings.USE_CHANGE_BEFORE_FILTER, false);
        myUseNumAfterFilter.setValue(settings.USE_CHANGE_AFTER_FILTER, false);
        myNumBefore.setValue(StringUtil.notNullize(settings.CHANGE_BEFORE), false);
        myNumAfter.setValue(StringUtil.notNullize(settings.CHANGE_AFTER), false);

        myDateFilter.initValues(settings);
    }

    /**
     * Stores what is shown in the settings.
     */
    @RequiredUIAccess
    protected void saveValues(T settings) {
        myDateFilter.saveValues(settings);

        settings.USE_CHANGE_BEFORE_FILTER = myUseNumBeforeFilter.getValueOrError();
        settings.USE_CHANGE_AFTER_FILTER = myUseNumAfterFilter.getValueOrError();
        settings.CHANGE_BEFORE = StringUtil.notNullize(myNumBefore.getValue());
        settings.CHANGE_AFTER = StringUtil.notNullize(myNumAfter.getValue());
    }

    @RequiredUIAccess
    @Override
    public T getSettings() {
        saveValues(mySettings);
        return mySettings;
    }

    @RequiredUIAccess
    @Override
    public void setSettings(T settings) {
        mySettings = settings;
        initValues(settings);
        updateEnabledControls();
    }

    @RequiredUIAccess
    @Override
    public LocalizeValue validateInput() {
        if (myUseNumAfterFilter.getValueOrError() && !isNumber(myNumAfter)) {
            return VcsLocalize.changesFilterNumberFromInvalid(myChangeNumberTitle);
        }
        if (myUseNumBeforeFilter.getValueOrError() && !isNumber(myNumBefore)) {
            return VcsLocalize.changesFilterNumberToInvalid(myChangeNumberTitle);
        }
        return myDateFilter.validateInput();
    }

    private static boolean isNumber(TextBox box) {
        try {
            Long.parseLong(StringUtil.notNullize(box.getValue()));
            return true;
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    @RequiredUIAccess
    @Override
    public void updateEnabledControls() {
        myFields.updateEnabled();
        myDateFilter.updateEnabled();
    }

    @Override
    public void addChangeListener(@RequiredUIAccess Runnable listener) {
        myFields.addChangeListener(listener);
        myDateFilter.addChangeListener(listener);
    }

    @Override
    public String getDimensionServiceKey() {
        return getClass().getName();
    }
}
