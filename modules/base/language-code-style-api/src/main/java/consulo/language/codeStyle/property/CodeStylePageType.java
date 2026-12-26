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

/**
 * A page (tab) in the code style settings of a language. A language may have pages of its own beside {@link StandardCodeStylePages}.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public record CodeStylePageType(String id, LocalizeValue title) {
}
