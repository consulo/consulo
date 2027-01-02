package consulo.ide.impl.idea.codeInspection.ui.actions;

import consulo.application.AllIcons;
import consulo.application.ReadAction;
import consulo.dataContext.DataContext;
import consulo.ide.impl.idea.codeInspection.ui.InspectionResultsView;
import consulo.ide.impl.idea.codeInspection.ui.InspectionTree;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.impl.internal.inspection.RunInspectionIntention;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.inspection.scheme.ModifiableModel;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DefaultActionGroup;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * @author anna
 * @since 2006-01-11
 */
public class InspectionsOptionsToolbarAction extends LegacyAnAction {
    private final InspectionResultsView myView;

    public InspectionsOptionsToolbarAction(InspectionResultsView view) {
        super(getToolOptions(null), getToolOptions(null), AllIcons.General.InspectionsTrafficOff);
        myView = view;
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        DefaultActionGroup options = new DefaultActionGroup();
        List<AnAction> actions = createActions();
        for (AnAction action : actions) {
            options.add(action);
        }
        DataContext dataContext = e.getDataContext();
        ListPopup popup = JBPopupFactory.getInstance().createActionGroupPopup(
            getSelectedToolWrapper().getDisplayName().get(),
            options,
            dataContext,
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            false
        );
        InspectionResultsView.showPopup(e, popup);
    }

    private @Nullable InspectionToolWrapper getSelectedToolWrapper() {
        return myView.getTree().getSelectedToolWrapper();
    }

    @Override
    public void update(AnActionEvent e) {
        if (!myView.isSingleToolInSelection()) {
            e.getPresentation().setEnabled(false);
            return;
        }
        InspectionToolWrapper toolWrapper = getSelectedToolWrapper();
        assert toolWrapper != null;
        HighlightDisplayKey key = toolWrapper.getHighlightDisplayKey();
        if (key == null) {
            e.getPresentation().setEnabled(false);
        }
        e.getPresentation().setEnabled(true);
        LocalizeValue text = getToolOptions(toolWrapper);
        e.getPresentation().setText(text);
        e.getPresentation().setDescription(text);
    }

    private static LocalizeValue getToolOptions(@Nullable InspectionToolWrapper toolWrapper) {
        return InspectionLocalize.inspectionsViewOptionsTitle(toolWrapper != null ? toolWrapper.getDisplayName() : "");
    }

    public List<AnAction> createActions() {
        List<AnAction> result = new ArrayList<>();
        final InspectionTree tree = myView.getTree();
        final InspectionToolWrapper toolWrapper = tree.getSelectedToolWrapper();
        if (toolWrapper == null) {
            return result;
        }
        HighlightDisplayKey key = toolWrapper.getHighlightDisplayKey();
        if (key == null) {
            return result;
        }

        result.add(new DisableInspectionAction(key));

        result.add(new LegacyAnAction(InspectionLocalize.runInspectionOnFileIntentionText()) {
            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                PsiElement psiElement = getPsiElement(tree);
                assert psiElement != null;
                new RunInspectionIntention(toolWrapper).chooseScopeAndRun(myView.getProject(), psiElement.getContainingFile());
            }

            @Override
            public void update(AnActionEvent e) {
                e.getPresentation().setEnabled(ReadAction.compute(() -> getPsiElement(tree)) != null);
            }

            private @Nullable PsiElement getPsiElement(InspectionTree tree) {
                RefEntity[] selectedElements = tree.getSelectedElements();

                PsiElement psiElement;
                if (selectedElements.length > 0 && selectedElements[0] instanceof RefElement) {
                    psiElement = ((RefElement) selectedElements[0]).getPsiElement();
                }
                else {
                    psiElement = null;
                }
                return psiElement;
            }
        });

        result.add(new SuppressActionWrapper(myView.getProject(), toolWrapper, tree.getSelectedNodes()));

        return result;
    }

    private class DisableInspectionAction extends AnAction {
        private final HighlightDisplayKey myKey;

        public DisableInspectionAction(HighlightDisplayKey key) {
            super(InspectionLocalize.disableInspectionActionName());
            myKey = key;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            try {
                if (myView.isProfileDefined()) {
                    ModifiableModel model = myView.getCurrentProfile().getModifiableModel();
                    model.disableTool(myKey.toString(), myView.getProject());
                    model.commit();
                    myView.updateCurrentProfile();
                }
                else {
                    RefEntity[] selectedElements = myView.getTree().getSelectedElements();
                    Set<PsiElement> files = new HashSet<>();
                    Project project = myView.getProject();
                    InspectionProjectProfileManager profileManager = InspectionProjectProfileManager.getInstance(project);
                    for (RefEntity selectedElement : selectedElements) {
                        if (selectedElement instanceof RefElement) {
                            PsiElement element = ((RefElement) selectedElement).getPsiElement();
                            files.add(element);
                        }
                    }
                    ModifiableModel model = ((InspectionProfileImpl) profileManager.getInspectionProfile()).getModifiableModel();
                    for (PsiElement element : files) {
                        model.disableTool(myKey.toString(), element);
                    }
                    model.commit();
                    DaemonCodeAnalyzer.getInstance(project).restart();
                }
            }
            catch (IOException e1) {
                MessageBoxes.okError(LocalizeValue.of(e1.getMessage())).title(CommonLocalize.titleError()).showAsync(myView.getProject());
            }
        }
    }
}
