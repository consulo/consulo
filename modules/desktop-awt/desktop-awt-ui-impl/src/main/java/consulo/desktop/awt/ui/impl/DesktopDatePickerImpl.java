/*
 * Copyright 2013-2024 consulo.io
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
package consulo.desktop.awt.ui.impl;

import consulo.desktop.awt.ui.impl.event.DesktopAWTInputDetails;
import consulo.desktop.awt.ui.impl.facade.FromSwingComponentWrapper;
import consulo.desktop.awt.ui.impl.base.SwingComponentDelegate;
import consulo.ui.Component;
import consulo.ui.DatePicker;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ValueComponentEvent;
import org.jspecify.annotations.Nullable;
import org.jdesktop.swingx.JXDatePicker;

import java.util.Date;

/**
 * @author VISTALL
 * @since 2024-12-13
 */
public class DesktopDatePickerImpl extends SwingComponentDelegate<DesktopDatePickerImpl.DatePickerImpl> implements DatePicker {
    public class DatePickerImpl extends JXDatePicker implements FromSwingComponentWrapper {
        
        @Override
        public Component toUIComponent() {
            return DesktopDatePickerImpl.this;
        }
    }

    private final String myDatePattern;

    private boolean myFireListeners = true;

    public DesktopDatePickerImpl(String datePattern) {
        myDatePattern = datePattern;
    }

    @Override
    protected DatePickerImpl createComponent() {
        DatePickerImpl picker = new DatePickerImpl();

        if (myDatePattern != null) {
            picker.setFormats(myDatePattern);
        }

        // a date picked in the calendar and one typed in the field both end up here
        picker.addPropertyChangeListener("date", event -> fireValueChanged());
        return picker;
    }

    @Override
    public @Nullable Date getValue() {
        return toAWTComponent().getDate();
    }

    @RequiredUIAccess
    @Override
    public void setValue(Date value, boolean fireListeners) {
        myFireListeners = fireListeners;
        try {
            toAWTComponent().setDate(value);
        }
        finally {
            myFireListeners = true;
        }
    }

    @SuppressWarnings("unchecked")
    @RequiredUIAccess
    private void fireValueChanged() {
        if (myFireListeners) {
            getListenerDispatcher(ValueComponentEvent.class)
                .onEvent(new ValueComponentEvent(this, getValue(), DesktopAWTInputDetails.currentEvent(toAWTComponent())));
        }
    }
}
