package consulo.ide.impl.idea.codeInspection.ex;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.HtmlChunk;
import consulo.codeEditor.Editor;
import consulo.component.util.Iconable;
import consulo.language.editor.impl.internal.inspection.EditInspectionToolsSettingsAction;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.image.Image;

public class CustomEditInspectionToolsSettingsAction implements LocalQuickFix, Iconable {
  private final EditInspectionToolsSettingsAction myEditInspectionToolsSettingsAction;   // we delegate due to priority
  private final HighlightDisplayKey myDisplayKey;
  private final LocalizeValue myText;

  public CustomEditInspectionToolsSettingsAction(HighlightDisplayKey displayKey, LocalizeValue text) {
    myEditInspectionToolsSettingsAction = new EditInspectionToolsSettingsAction(displayKey);
    myDisplayKey = displayKey;
    myText = text;
  }

  
  @Override
  public LocalizeValue getName() {
    return myText;
  }

  @Override
  public boolean isAvailable(ProblemDescriptor descriptor) {
    return myEditInspectionToolsSettingsAction.isAvailable(descriptor);
  }

  @Override
  public void applyFix(Project project, ProblemDescriptor descriptor) {
    myEditInspectionToolsSettingsAction.applyFix(project, descriptor);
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
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    InspectionToolWrapper toolWrapper =
      InspectionProjectProfileManager.getInstance(project).getInspectionProfile().getInspectionTool(myDisplayKey.toString(), project);
    if (toolWrapper == null) {
      return IntentionPreviewInfo.EMPTY;
    }
    return new IntentionPreviewInfo.Html(HtmlChunk.text(InspectionLocalize.editInspectionOptionsPreview(toolWrapper.getDisplayName())));
  }
}
