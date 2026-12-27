package consulo.ide.impl.idea.codeInspection.ui.actions;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.ide.impl.idea.codeInspection.ex.GlobalInspectionContextImpl;
import consulo.ide.impl.idea.codeInspection.ex.InspectionContextManager;
import consulo.ide.impl.idea.codeInspection.ui.InspectionTreeNode;
import consulo.ide.impl.idea.codeInspection.ui.ProblemDescriptionNode;
import consulo.ide.impl.idea.codeInspection.ui.RefElementNode;
import consulo.language.Language;
import consulo.language.editor.inspection.CommonProblemDescriptor;
import consulo.language.editor.inspection.CustomSuppressableInspectionTool;
import consulo.language.editor.inspection.InspectionSuppressor;
import consulo.language.editor.inspection.InspectionTool;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.SuppressIntentionActionFromFix;
import consulo.language.editor.inspection.SuppressQuickFix;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.intention.SuppressIntentionAction;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiModificationTracker;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.LegacyAnAction;
import consulo.ui.ex.action.CompactActionGroup;
import consulo.ui.ex.awt.tree.TreeUtil;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import javax.swing.tree.TreeNode;
import javax.swing.tree.TreePath;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * @author anna
 * @since 2007-01-29
 */
public class SuppressActionWrapper extends ActionGroup implements CompactActionGroup, AnActionWithSyncUpdate {
    private final Project myProject;
    private final Set<InspectionTreeNode> myNodesToSuppress = new HashSet<>();
    private final InspectionToolWrapper myToolWrapper;
    private static final Logger LOG = Logger.getInstance(SuppressActionWrapper.class);

    public SuppressActionWrapper(
        Project project,
        InspectionToolWrapper toolWrapper,
        TreePath[] paths
    ) {
        super(InspectionLocalize.suppressInspectionProblem(), false);
        myProject = project;
        for (TreePath path : paths) {
            Object node = path.getLastPathComponent();
            if (!(node instanceof TreeNode)) {
                continue;
            }
            TreeUtil.traverse((TreeNode)node, node1 -> {    //fetch leaves
                InspectionTreeNode n = (InspectionTreeNode)node1;
                if (n.isLeaf()) {
                    myNodesToSuppress.add(n);
                }
                return true;
            });
        }
        myToolWrapper = toolWrapper;
    }

    @Override
    
    public SuppressTreeAction[] getChildren(@Nullable AnActionEvent e) {
        SuppressIntentionAction[] suppressActions = getSuppressActions(myToolWrapper);
        if (suppressActions.length == 0) {
            return new SuppressTreeAction[0];
        }
        SuppressTreeAction[] actions = new SuppressTreeAction[suppressActions.length];
        for (int i = 0; i < suppressActions.length; i++) {
            SuppressIntentionAction suppressAction = suppressActions[i];
            actions[i] = new SuppressTreeAction(suppressAction);
        }
        return actions;
    }

    private static SuppressIntentionAction[] getSuppressActions(InspectionToolWrapper toolWrapper) {
        InspectionTool tool = toolWrapper.getTool();
        if (tool instanceof CustomSuppressableInspectionTool customSuppressableInspectionTool) {
            SuppressIntentionAction[] actions = customSuppressableInspectionTool.getSuppressActions(null);
            return actions == null ? SuppressIntentionAction.EMPTY_ARRAY : actions;
        }
        List<LocalQuickFix> actions = new ArrayList<>(Arrays.asList(tool.getBatchSuppressActions(null)));
        if (actions.isEmpty()) {
            Language language = toolWrapper.getLanguage();
            if (language != null) {
                for (InspectionSuppressor suppressor : InspectionSuppressor.forLanguage(language)) {
                    Collections.addAll(actions, suppressor.getSuppressActions(null, tool.getShortName()));
                }
            }
        }
        return ContainerUtil.map2Array(
            actions,
            SuppressIntentionAction.class,
            fix -> SuppressIntentionActionFromFix.convertBatchToSuppressIntentionAction((SuppressQuickFix) fix)
        );
    }

    @RequiredUIAccess
    private boolean suppress(
        PsiElement element,
        CommonProblemDescriptor descriptor,
        SuppressIntentionAction action,
        RefEntity refEntity
    ) {
        PsiModificationTracker tracker = PsiManager.getInstance(myProject).getModificationTracker();
        Application.get().runWriteAction(() -> {
            PsiDocumentManager.getInstance(myProject).commitAllDocuments();
            try {
                long startModificationCount = tracker.getModificationCount();

                PsiElement container = null;
                if (action instanceof SuppressIntentionActionFromFix suppressIntentionActionFromFix) {
                    container = suppressIntentionActionFromFix.getContainer(element);
                }
                if (container == null) {
                    container = element;
                }

                if (action.isAvailable(myProject, null, element)) {
                    action.invoke(myProject, null, element);
                }
                if (startModificationCount != tracker.getModificationCount()) {
                    for (GlobalInspectionContextImpl context : InspectionContextManager.getInstance(myProject).getShownContexts()) {
                        context.ignoreElement(myToolWrapper.getTool(), container);
                        if (descriptor != null) {
                            context.getPresentation(myToolWrapper).ignoreCurrentElementProblem(refEntity, descriptor);
                        }
                    }
                }
            }
            catch (IncorrectOperationException e1) {
                LOG.error(e1);
            }
        });
        return true;
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(getSuppressActions(myToolWrapper).length > 0);
    }

    @RequiredReadAction
    private static Pair<PsiElement, CommonProblemDescriptor> getContentToSuppress(InspectionTreeNode node) {
        RefElement refElement = null;
        CommonProblemDescriptor descriptor = null;
        if (node instanceof RefElementNode elementNode) {
            RefEntity element = elementNode.getElement();
            refElement = element instanceof RefElement refElement1 ? refElement1 : null;
            descriptor = elementNode.getProblem();
        }
        else if (node instanceof ProblemDescriptionNode descriptionNode) {
            RefEntity element = descriptionNode.getElement();
            refElement = element instanceof RefElement refElement1 ? refElement1 : null;
            descriptor = descriptionNode.getDescriptor();
        }
        PsiElement element = descriptor instanceof ProblemDescriptor problemDescriptor
            ? problemDescriptor.getPsiElement()
            : refElement != null
            ? refElement.getPsiElement()
            : null;
        return Pair.create(element, descriptor);
    }

    public class SuppressTreeAction extends LegacyAnAction {
        private final SuppressIntentionAction mySuppressAction;

        public SuppressTreeAction(SuppressIntentionAction suppressAction) {
            super(suppressAction.getText());
            mySuppressAction = suppressAction;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(getTemplatePresentation().getTextValue())
                .inLater()
                .run(() -> {
                    for (InspectionTreeNode node : myNodesToSuppress) {
                        Pair<PsiElement, CommonProblemDescriptor> content = getContentToSuppress(node);
                        if (content.first == null) {
                            break;
                        }
                        PsiElement element = content.first;
                        RefEntity refEntity = null;
                        if (node instanceof RefElementNode refElementNode) {
                            refEntity = refElementNode.getElement();
                        }
                        else if (node instanceof ProblemDescriptionNode problemDescriptionNode) {
                            refEntity = problemDescriptionNode.getElement();
                        }
                        if (!suppress(element, content.second, mySuppressAction, refEntity)) {
                            break;
                        }
                    }
                    for (GlobalInspectionContextImpl context : InspectionContextManager.getInstance(myProject).getShownContexts()) {
                        context.refreshViews();
                    }
                    CommandProcessor.getInstance().markCurrentCommandAsGlobal(myProject);
                });
        }

        @Override
        public void update(AnActionEvent e) {
            if (!ReadAction.compute(this::isAvailable)) {
                e.getPresentation().setVisible(false);
            }
        }

        @RequiredReadAction
        public boolean isAvailable() {
            for (InspectionTreeNode node : myNodesToSuppress) {
                Pair<PsiElement, CommonProblemDescriptor> content = getContentToSuppress(node);
                if (content.first == null) {
                    continue;
                }
                PsiElement element = content.first;
                if (mySuppressAction.isAvailable(myProject, null, element)) {
                    return true;
                }
            }
            return false;
        }
    }
}
