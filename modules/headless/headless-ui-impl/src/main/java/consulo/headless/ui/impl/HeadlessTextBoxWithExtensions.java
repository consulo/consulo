/*
 * Copyright 2013-2026 consulo.io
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
package consulo.headless.ui.impl;

import consulo.ui.TextBoxWithExtensions;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Dummy-but-creatable headless {@link TextBoxWithExtensions}.
 *
 * @author VISTALL
 */
public class HeadlessTextBoxWithExtensions extends HeadlessTextBox implements TextBoxWithExtensions {
    private final List<Extension> myExtensions = new CopyOnWriteArrayList<>();

    public HeadlessTextBoxWithExtensions(@Nullable String text) {
        super(text);
    }

    @Override
    public TextBoxWithExtensions setExtensions(Extension... extensions) {
        myExtensions.clear();
        myExtensions.addAll(List.of(extensions));
        return this;
    }

    @Override
    public TextBoxWithExtensions addLastExtension(Extension extension) {
        myExtensions.add(extension);
        return this;
    }

    @Override
    public TextBoxWithExtensions addFirstExtension(Extension extension) {
        myExtensions.add(0, extension);
        return this;
    }

    public List<Extension> getExtensions() {
        return List.copyOf(myExtensions);
    }

    @Override
    public void setPlaceholder(consulo.localize.LocalizeValue text) {
    }
}
