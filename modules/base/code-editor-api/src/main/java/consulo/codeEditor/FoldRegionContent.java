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
package consulo.codeEditor;

import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.TextAttributesKey;
import org.jspecify.annotations.Nullable;

/**
 * What a custom fold region says, never how it looks - the counterpart of {@link InlayContent} for a region which stands
 * in for whole lines. Contains no pixel values, and its colours are keys of the colour scheme.
 *
 * @param html          the document shown in place of the folded lines
 * @param indentOffset  the offset in the document whose column the content starts at, so it lines up with the code it is
 *                      about; -1 for the start of the line
 * @param textKey       what the text is coloured with
 * @param codeKey       what a piece of code inside the text is coloured with
 * @param linkColorKey  the colour of a link, the colour of the text when the scheme has none
 * @param guideColorKey the colour of the line drawn along the left of the content
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public record FoldRegionContent(
    String html,
    int indentOffset,
    TextAttributesKey textKey,
    TextAttributesKey codeKey,
    @Nullable EditorColorKey linkColorKey,
    @Nullable EditorColorKey guideColorKey
) {
}
