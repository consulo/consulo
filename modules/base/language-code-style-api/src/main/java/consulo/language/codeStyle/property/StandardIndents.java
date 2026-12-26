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

import java.util.List;

/**
 * What the page of the indents usually has.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class StandardIndents {
    public static final List<CodeStyleProperty<?>> BASIC = List.of(
        StandardCodeStyle.USE_TAB_CHARACTER,
        StandardCodeStyle.TAB_SIZE,
        StandardCodeStyle.INDENT_SIZE
    );

    public static final List<CodeStyleProperty<?>> SMART = List.of(
        StandardCodeStyle.USE_TAB_CHARACTER,
        StandardCodeStyle.SMART_TABS,
        StandardCodeStyle.TAB_SIZE,
        StandardCodeStyle.INDENT_SIZE,
        StandardCodeStyle.CONTINUATION_INDENT_SIZE,
        StandardCodeStyle.KEEP_INDENTS_ON_EMPTY_LINES
    );

    private StandardIndents() {
    }
}
