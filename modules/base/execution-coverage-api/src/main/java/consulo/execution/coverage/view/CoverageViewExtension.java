package consulo.execution.coverage.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.execution.coverage.CoverageDataManager;
import consulo.execution.coverage.CoverageSuitesBundle;
import consulo.execution.coverage.CoverageViewManager;
import consulo.execution.coverage.localize.ExecutionCoverageLocalize;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.virtualFileSystem.VirtualFile;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.List;

public abstract class CoverageViewExtension {
    protected final Project myProject;
    private final CoverageSuitesBundle mySuitesBundle;
    private final CoverageViewManager.StateBean myStateBean;
    private final CoverageDataManager myCoverageDataManager;

    public CoverageViewExtension(Project project, CoverageSuitesBundle suitesBundle, CoverageViewManager.StateBean stateBean) {
        myProject = project;
        mySuitesBundle = suitesBundle;
        myStateBean = stateBean;
        myCoverageDataManager = CoverageDataManager.getInstance(myProject);
    }

    public Project getProject() {
        return myProject;
    }

    public CoverageSuitesBundle getSuitesBundle() {
        return mySuitesBundle;
    }

    public CoverageViewManager.StateBean getStateBean() {
        return myStateBean;
    }

    public CoverageDataManager getCoverageDataManager() {
        return myCoverageDataManager;
    }

    public abstract List<AbstractTreeNode> getChildrenNodes(AbstractTreeNode node);

    public abstract List<CoverageViewColumn> createColumns();

    public abstract @Nullable PsiElement getParentElement(PsiElement element);

    public abstract AbstractTreeNode createRootNode();

    @RequiredReadAction
    public boolean canSelectInCoverageView(Object object) {
        return object instanceof VirtualFile virtualFile && PsiManager.getInstance(myProject).findFile(virtualFile) != null;
    }

    @RequiredReadAction
    public @Nullable PsiElement getElementToSelect(Object object) {
        if (object instanceof PsiElement element) {
            return element;
        }
        return object instanceof VirtualFile virtualFile ? PsiManager.getInstance(myProject).findFile(virtualFile) : null;
    }

    public @Nullable VirtualFile getVirtualFile(Object object) {
        return switch (object) {
            case PsiDirectory directory -> directory.getVirtualFile();
            case PsiElement element -> {
                PsiFile containingFile = element.getContainingFile();
                yield containingFile != null ? containingFile.getVirtualFile() : null;
            }
            case VirtualFile virtualFile -> virtualFile;
            default -> null;
        };
    }

    public List<AbstractTreeNode> createTopLevelNodes() {
        return Collections.emptyList();
    }

    public boolean supportFlattenPackages() {
        return false;
    }

    /**
     * Whether the element is left out when the fully covered ones are hidden. Not asked for the elements which only hold other ones,
     * those are left out together with everything in them.
     */
    @RequiredReadAction
    public boolean isFullyCovered(AbstractTreeNode node) {
        boolean hasCoverage = false;
        for (CoverageViewColumn column : createColumns()) {
            CoverageRatio ratio = column.getValue(node);
            if (ratio != null) {
                if (!ratio.isFull()) {
                    return false;
                }
                hasCoverage = true;
            }
        }
        return hasCoverage;
    }

    /**
     * What the elements with a coverage of their own are, in the plural: files, classes.
     */
    public LocalizeValue getElementsName() {
        return ExecutionCoverageLocalize.coverageFiles();
    }

    public LocalizeValue getElementsCapitalisedName() {
        return ExecutionCoverageLocalize.coverageFilesCapitalised();
    }
}