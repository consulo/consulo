/*
 * Copyright 2013-2027 consulo.io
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
package consulo.language.editor.intention;

import consulo.localize.LocalizeValue;
import consulo.virtualFileSystem.fileType.FileType;

/**
 * An example of what an {@link IntentionTool} does, shown in the settings. The caret or the changed place can be marked with
 * {@code <spot></spot>}.
 *
 * @author VISTALL
 * @since 2027-01-02
 */
public record IntentionExample(FileType fileType, LocalizeValue before, LocalizeValue after) {
}
