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

package consulo.ide.impl.idea.application.options.colors;

import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

public interface PreviewPanel {
    class Empty implements PreviewPanel {
        @Override
        public @Nullable Component getComponent() {
            return null;
        }

        @Override
        @RequiredUIAccess
        public void updateView() {
        }

        @Override
        public void addListener(ColorAndFontSettingsListener listener) {
        }

        @Override
        @RequiredUIAccess
        public void blinkSelectedHighlightType(Object selected) {
        }

        @Override
        public void disposeUIResources() {
        }
    }

    /**
     * @return null if the page has nothing to preview
     */
    @Nullable Component getComponent();

    /**
     * @return true if the preview takes the height which the options leave, false if it is a row below them
     */
    default boolean isResizable() {
        return true;
    }

    @RequiredUIAccess
    void updateView();

    @RequiredUIAccess
    void blinkSelectedHighlightType(Object selected);

    void addListener(ColorAndFontSettingsListener listener);

    void disposeUIResources();
}
