package consulo.language.editor.refactoring.action;

import consulo.application.AllIcons;
import consulo.component.util.Iconable;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.intention.HighPriorityAction;
import consulo.ui.image.Image;

/**
 * @author anna
 * @since 2011-11-11
 */
public abstract class BaseRefactoringIntentionAction implements LocalQuickFix, Iconable, HighPriorityAction {

  @Override
  public Image getIcon(int flags) {
    return AllIcons.Actions.RefactoringBulb;
  }
}
