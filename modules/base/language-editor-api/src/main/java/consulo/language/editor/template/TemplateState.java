/*
 * Copyright 2013-2022 consulo.io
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
package consulo.language.editor.template;

import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.document.util.TextRange;
import consulo.language.editor.template.event.TemplateEditingListener;

import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 20-Mar-22
 */
public interface TemplateState extends Disposable {
  @Nullable TextRange getCurrentVariableRange();

  int getCurrentVariableNumber();

  boolean isLastVariable();

  @Nullable TextResult getVariableValue(String name);

  void nextTab();

  void cancelTemplate();

  default void gotoEnd() {
    gotoEnd(true);
  }

  void gotoEnd(boolean brokenOff);

  int getSegmentsCount();

  
  TextRange getSegmentRange(int index);

  @Nullable TextRange getVariableRange(String varName);

  
  Editor getEditor();

  boolean isFinished();

  /**
   * Shows the variable being edited as selected or as not: it is not while something beside it, such as the options
   * of an in-place refactoring, has the attention.
   */
  void focusCurrentHighlighter(boolean toSelect);

  void addTemplateStateListener(TemplateEditingListener listener);
}
