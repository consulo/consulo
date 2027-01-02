/*
 * Copyright 2000-2013 JetBrains s.r.o.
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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.ui.ex.action.AnAction;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolder;

import org.jspecify.annotations.Nullable;
import java.util.List;

/**
 * Manager for intentions. All intentions must be registered here.
 *
 * @see IntentionTool
 */
@ServiceAPI(ComponentScope.APPLICATION)
public abstract class IntentionManager  {
  /**
   * Key to be used within {@link UserDataHolder} in order to check presence of explicit indication on if intentions sub-menu
   * should be shown.
   */
  public static final Key<Boolean> SHOW_INTENTION_OPTIONS_KEY = Key.create("SHOW_INTENTION_OPTIONS_KEY");

  
  public static IntentionManager getInstance() {
    return Application.get().getInstance(IntentionManager.class);
  }

  /**
   * Returns all registered intentions which are available now
   * (not disabled via Settings|Intentions or Alt-Enter|Disable intention quick fix)
   */
  public abstract List<IntentionTool> getAvailableIntentionTools();

  /**
   * @return the actions which apply the fixes the intention offers at the caret, for a menu or a popup of its own
   */
  @RequiredReadAction
  public abstract List<AnAction> createActions(IntentionTool tool, Editor editor, PsiFile file);

  /**
   * @return actions used as additional options for the given problem.
   * E.g. actions for suppress the problem via comment, javadoc or annotation,
   * and edit corresponding inspection settings.
   */
  public abstract List<LocalQuickFix> getStandardIntentionOptions(HighlightDisplayKey displayKey, PsiElement context);

  /**
   * @return "Fix all '' inspections problems for a file" intention if toolWrapper is local inspection or simple global one
   */
  public abstract @Nullable LocalQuickFix createFixAllIntention(InspectionToolWrapper toolWrapper, QuickFix<?> fix);

  /**
   * @return intention to start code cleanup on file
   */
  public abstract LocalQuickFix createCleanupAllIntention();

  /**
   * @return options for cleanup intention {@link #createCleanupAllIntention()}
   * e.g. edit enabled cleanup inspections or starting cleanup on predefined scope
   */
  public abstract List<LocalQuickFix> getCleanupIntentionOptions();
}
