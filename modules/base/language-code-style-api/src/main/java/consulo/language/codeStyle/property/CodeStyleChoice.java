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
package consulo.language.codeStyle.property;

import consulo.localize.LocalizeValue;

import java.util.List;

/**
 * A value of a property which has a fixed list of them.
 *
 * @param value    what the formatter gets
 * @param text     the word it is saved with, the same one as in {@code .editorconfig}
 * @param title    what the user sees
 * @param oldTexts what stands for it in the XML of older versions
 * @author VISTALL
 * @since 2026-12-26
 */
public record CodeStyleChoice<T>(T value, String text, LocalizeValue title, List<String> oldTexts) {
    public CodeStyleChoice(T value, String text, LocalizeValue title) {
        this(value, text, title, List.of());
    }
}
