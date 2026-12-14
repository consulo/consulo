/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.ide.impl.idea.testIntegration;

import consulo.navigation.NavigationRunner;
import consulo.ide.impl.idea.codeInsight.navigation.GotoTargetHandler;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.keymap.util.KeymapUtil;
import jakarta.annotation.Nonnull;
import consulo.language.editor.testIntegration.TestCreator;
import consulo.language.editor.testIntegration.TestFinderHelper;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.execution.executor.DefaultRunExecutor;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.ex.action.Shortcut;
import consulo.codeEditor.Editor;
import consulo.ui.ex.keymap.Keymap;
import consulo.ui.ex.keymap.KeymapManager;
import consulo.project.Project;
import consulo.navigation.Navigatable;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.util.collection.SmartList;
import consulo.ui.image.Image;

import org.jspecify.annotations.Nullable;
import java.util.Collection;
import java.util.List;

public class GotoTestOrCodeHandler extends GotoTargetHandler {
  @Override
  protected String getFeatureUsedKey() {
    return "navigation.goto.testOrCode";
  }

  @Override
  protected @Nullable GotoData getSourceAndTargetElements(final Editor editor, final PsiFile file) {
    PsiElement selectedElement = getSelectedElement(editor, file);
    PsiElement sourceElement = TestFinderHelper.findSourceElement(selectedElement);
    if (sourceElement == null) return null;

    List<AdditionalAction> actions = new SmartList<>();

    Collection<PsiElement> candidates;
    if (TestFinderHelper.isTest(selectedElement)) {
      candidates = TestFinderHelper.findClassesForTest(selectedElement);
    }
    else {
      candidates = TestFinderHelper.findTestsForClass(selectedElement);
      final TestCreator creator = TestCreator.forLanguage(file.getLanguage());
      if (creator != null && creator.isAvailable(file.getProject(), editor, file)) {
        actions.add(new AdditionalAction() {
          
          @Override
          public String getText() {
            return "Create New Test…";
          }

          @Override
          public Image getIcon() {
            return PlatformIconGroup.actionsIntentionbulb();
          }

          @Override
          public void execute() {
            creator.createTest(file.getProject(), editor, file);
          }
        });
      }
    }

    return new GotoData(sourceElement, PsiUtilCore.toPsiElementArray(candidates), actions);
  }

  
  public static PsiElement getSelectedElement(Editor editor, PsiFile file) {
    return PsiUtilCore.getElementAtOffset(file, editor.getCaretModel().getOffset());
  }

  @Override
  protected boolean shouldSortTargets() {
    return false;
  }

  @Nonnull
  @Override
  protected LocalizeValue getChooserTitle(PsiElement sourceElement, String name, int length, boolean finished) {
    String suffix = finished ? "" : " so far";
    return TestFinderHelper.isTest(sourceElement)
      ? CodeInsightLocalize.gotoTestChoosertitleSubject(name, length, suffix)
      : CodeInsightLocalize.gotoTestChoosertitleTest(name, length, suffix);
  }

  @Nonnull
  @Override
  protected LocalizeValue getFindUsagesTitle(PsiElement sourceElement, String name, int length) {
    return TestFinderHelper.isTest(sourceElement)
      ? CodeInsightLocalize.gotoTestFindusagesSubjectTitle(name)
      : CodeInsightLocalize.gotoTestFindusagesTestTitle(name);
  }

  @Override
  protected String getNotFoundMessage(Project project, Editor editor, PsiFile file) {
    return CodeInsightLocalize.gotoTestNotfound().get();
  }

  @Override
  protected @Nullable String getAdText(PsiElement source, int length) {
    if (length > 0 && !TestFinderHelper.isTest(source)) {
      Keymap keymap = KeymapManager.getInstance().getActiveKeymap();
      Shortcut[] shortcuts = keymap.getShortcuts(DefaultRunExecutor.getRunExecutorInstance().getContextActionId());
      if (shortcuts.length > 0) {
        return ("Press " + KeymapUtil.getShortcutText(shortcuts[0]) + " to run selected tests");
      }
    }
    return null;
  }

  @Override
  protected void navigateToElement(Navigatable element) {
    if (element instanceof PsiElement) {
      PopupNavigationUtil.activateFileWithPsiElement((PsiElement)element, true);
    }
    else {
      NavigationRunner.navigate(null, element, true);
    }
  }
}
