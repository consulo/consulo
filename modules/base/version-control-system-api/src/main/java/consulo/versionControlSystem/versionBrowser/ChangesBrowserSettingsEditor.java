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
package consulo.versionControlSystem.versionBrowser;

import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * The criteria the committed changes are searched by.
 *
 * @author yole
 * @since 2006-12-05
 */
public interface ChangesBrowserSettingsEditor<T extends ChangeBrowserSettings> {
    Component getComponent();

    /**
     * Stores what is shown in the settings given to {@link #setSettings} and returns them.
     */
    @RequiredUIAccess
    T getSettings();

    @RequiredUIAccess
    void setSettings(T settings);

    /**
     * @return what is wrong, or empty when the values can be used
     */
    @RequiredUIAccess
    LocalizeValue validateInput();

    /**
     * Enables the fields which can be edited, after the component as a whole was enabled.
     */
    @RequiredUIAccess
    void updateEnabledControls();

    /**
     * @param listener called when the user changed a value, so {@link #validateInput()} may answer something else
     */
    void addChangeListener(@RequiredUIAccess Runnable listener);

    String getDimensionServiceKey();
}
