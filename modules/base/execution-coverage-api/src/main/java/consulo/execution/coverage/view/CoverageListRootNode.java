package consulo.execution.coverage.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.language.psi.PsiNamedElement;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.ui.ex.tree.PresentationData;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;

import java.util.Collection;
import java.util.List;

/**
 * @author anna
 * @since 2012-01-05
 */
public class CoverageListRootNode extends CoverageListNode {
    public CoverageListRootNode(
        Project project,
        PsiNamedElement classOrPackage,
        CoverageSuitesBundle bundle,
        CoverageViewManager.StateBean stateBean
    ) {
        super(project, classOrPackage, bundle, stateBean);
    }

    @Override
    @RequiredReadAction
    public Collection<? extends AbstractTreeNode> getChildren() {
        CoverageViewExtension extension =
            myBundle.getCoverageEngine().createCoverageViewExtension(getProject(), myBundle, myStateBean);
        // the option is shared by all engines
        if (!myStateBean.myFlattenPackages || !extension.supportFlattenPackages()) {
            return super.getChildren();
        }
        List<AbstractTreeNode> nodes = extension.createTopLevelNodes();
        for (AbstractTreeNode node : nodes) {
            node.setParent(this);
        }
        return nodes;
    }

    @Override
    protected void update(PresentationData presentation) {
        super.update(presentation);
        // the default package of a language has no name
        if (presentation.getPresentableText().isEmpty()) {
            presentation.setPresentableText(ExecutionCoverageLocalize.coverageViewPackagesRoot());
        }
    }
}
