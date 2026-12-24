package consulo.ide.impl.idea.codeInspection.ex;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.HtmlChunk;
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManager;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.image.Image;

public class CustomEditInspectionToolsSettingsAction implements SyntheticIntentionAction, Iconable {
  private final EditInspectionToolsSettingsAction myEditInspectionToolsSettingsAction;   // we delegate due to priority
  private final HighlightDisplayKey myDisplayKey;
  private final LocalizeValue myText;

  public CustomEditInspectionToolsSettingsAction(HighlightDisplayKey displayKey, LocalizeValue text) {
    myEditInspectionToolsSettingsAction = new EditInspectionToolsSettingsAction(displayKey);
    myDisplayKey = displayKey;
    myText = text;
  }

  
  @Override
  public LocalizeValue getText() {
    return myText;
  }

  @Override
  public boolean isAvailable(Project project, Editor editor, PsiFile file) {
    return myEditInspectionToolsSettingsAction.isAvailable(project, editor, file);
  }

  @Override
  public void invoke(Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
    myEditInspectionToolsSettingsAction.invoke(project, editor, file);
  }

  @Override
  public boolean startInWriteAction() {
    return myEditInspectionToolsSettingsAction.startInWriteAction();
  }

  @Override
  public Image getIcon(@IconFlags int flags) {
    return myEditInspectionToolsSettingsAction.getIcon(flags);
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    InspectionToolWrapper toolWrapper =
      InspectionProjectProfileManager.getInstance(project).getInspectionProfile().getInspectionTool(myDisplayKey.toString(), project);
    if (toolWrapper == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    return new IntentionPreviewInfo.Html(HtmlChunk.text(InspectionLocalize.editInspectionOptionsPreview(toolWrapper.getDisplayName())));
  }
}
