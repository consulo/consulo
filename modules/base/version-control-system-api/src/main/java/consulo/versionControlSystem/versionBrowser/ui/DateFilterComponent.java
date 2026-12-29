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

import consulo.application.util.DateFormatUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.DatePicker;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.util.FormBuilder;
import consulo.versionControlSystem.localize.VcsLocalize;
import consulo.versionControlSystem.versionBrowser.ChangeBrowserSettings;
import org.jspecify.annotations.Nullable;

import java.util.Date;

/**
 * The period of the changes, each end of it is optional.
 *
 * @author yole
 */
public final class DateFilterComponent {
    private final CheckBox myUseDateAfterFilter;
    private final CheckBox myUseDateBeforeFilter;
    private final DatePicker myDateAfter;
    private final DatePicker myDateBefore;

    private final FilterFields myFields = new FilterFields();
    private final Component myComponent;

    @RequiredUIAccess
    public DateFilterComponent() {
        String datePattern = DateFormatUtil.getDateTimeFormat().toPattern();
        myUseDateAfterFilter = CheckBox.create(VcsLocalize.checkboxShowChangesAfterDate());
        myDateAfter = DatePicker.create(datePattern);
        myUseDateBeforeFilter = CheckBox.create(VcsLocalize.checkboxShowChangesBeforeDate());
        myDateBefore = DatePicker.create(datePattern);

        myFields.add(myUseDateAfterFilter, myDateAfter);
        myFields.add(myUseDateBeforeFilter, myDateBefore);

        myComponent = LabeledLayout.create(
            VcsLocalize.borderChangesFilterDateFilter(),
            FormBuilder.create()
                .addLabeled(myUseDateAfterFilter, myDateAfter)
                .addLabeled(myUseDateBeforeFilter, myDateBefore)
                .build()
        );
    }

    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    public void initValues(ChangeBrowserSettings settings) {
        myUseDateBeforeFilter.setValue(settings.USE_DATE_BEFORE_FILTER, false);
        myUseDateAfterFilter.setValue(settings.USE_DATE_AFTER_FILTER, false);
        myDateBefore.setValue(orToday(settings.getDateBefore()), false);
        myDateAfter.setValue(orToday(settings.getDateAfter()), false);
        updateEnabled();
    }

    // a picker shows some date in any case, so it has to have one
    private static Date orToday(@Nullable Date date) {
        return date == null ? new Date() : date;
    }

    @RequiredUIAccess
    public void saveValues(ChangeBrowserSettings settings) {
        settings.USE_DATE_BEFORE_FILTER = myUseDateBeforeFilter.getValueOrError();
        settings.USE_DATE_AFTER_FILTER = myUseDateAfterFilter.getValueOrError();
        // a date is only stored when it was asked for: getDateAfterFilter() does not look at the flag
        settings.setDateBefore(settings.USE_DATE_BEFORE_FILTER ? myDateBefore.getValue() : null);
        settings.setDateAfter(settings.USE_DATE_AFTER_FILTER ? myDateAfter.getValue() : null);
    }

    /**
     * @return what is wrong, or empty when the values can be used
     */
    @RequiredUIAccess
    public LocalizeValue validateInput() {
        if (myUseDateAfterFilter.getValueOrError() && myDateAfter.getValue() == null) {
            return VcsLocalize.changesFilterDateAfterInvalid();
        }
        if (myUseDateBeforeFilter.getValueOrError() && myDateBefore.getValue() == null) {
            return VcsLocalize.changesFilterDateBeforeInvalid();
        }
        return LocalizeValue.empty();
    }

    @RequiredUIAccess
    public void updateEnabled() {
        myFields.updateEnabled();
    }

    public void addChangeListener(@RequiredUIAccess Runnable listener) {
        myFields.addChangeListener(listener);
    }
}
