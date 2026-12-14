/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.impl.highlight;

import consulo.codeEditor.Editor;

import org.jspecify.annotations.Nullable;

// IMPL class hardcoding logic to react to errors/warnings found during highlighting
// DO NOT USE directly
public abstract class HighlightInfoProcessor {
  public void progressIsAdvanced(HighlightingSession highlightingSession, @Nullable Editor editor, double progress) {
  }

  private static final HighlightInfoProcessor EMPTY = new HighlightInfoProcessor() {
  };

  
  public static HighlightInfoProcessor getEmpty() {
    return EMPTY;
  }
}
