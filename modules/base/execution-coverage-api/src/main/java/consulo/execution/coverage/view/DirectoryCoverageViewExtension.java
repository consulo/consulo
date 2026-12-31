package consulo.execution.coverage.view;

import consulo.annotation.access.RequiredReadAction;
import consulo.execution.coverage.BaseCoverageAnnotator;
import consulo.execution.coverage.CoverageAnnotator;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author anna
 * @since 2012-01-09
 */
public class DirectoryCoverageViewExtension extends CoverageViewExtension {
    private final CoverageAnnotator myAnnotator;

    public DirectoryCoverageViewExtension(
        Project project,
        CoverageAnnotator annotator,
        CoverageSuitesBundle suitesBundle,
        CoverageViewManager.StateBean stateBean
    ) {
        super(project, suitesBundle, stateBean);
        myAnnotator = annotator;
    }

    @Override
    public List<CoverageViewColumn> createColumns() {
        return List.of(new FilesColumn(), new LinesColumn());
    }

    @Override
    public PsiElement getParentElement(PsiElement element) {
        PsiFile containingFile = element.getContainingFile();
        if (containingFile != null) {
            return containingFile.getContainingDirectory();
        }
        return null;
    }

    @Override
    @RequiredReadAction
    public AbstractTreeNode createRootNode() {
        VirtualFile baseDir = getProject().getBaseDir();
        return new CoverageListRootNode(
            getProject(),
            PsiManager.getInstance(getProject()).findDirectory(baseDir),
            getSuitesBundle(),
            getStateBean()
        );
    }

    @Override
    public List<AbstractTreeNode> getChildrenNodes(AbstractTreeNode node) {
        List<AbstractTreeNode> children = new ArrayList<>();
        if (node instanceof CoverageListNode) {
            Object val = node.getValue();
            if (val instanceof PsiFile) {
                return Collections.emptyList();
            }
            PsiDirectory psiDirectory = (PsiDirectory) val;
            PsiDirectory[] subdirectories =
                myProject.getApplication().runReadAction(psiDirectory::getSubdirectories);
            for (PsiDirectory subdirectory : subdirectories) {
                if (myAnnotator.getDirCoverageInfo(subdirectory, getSuitesBundle()) == null) {
                    continue;
                }
                children.add(new CoverageListNode(getProject(), subdirectory, getSuitesBundle(), getStateBean()));
            }
            PsiFile[] files =
                myProject.getApplication().runReadAction(psiDirectory::getFiles);
            for (PsiFile file : files) {
                if (myAnnotator.getFileCoverageInfo(file, getSuitesBundle()) == null) {
                    continue;
                }
                children.add(new CoverageListNode(getProject(), file, getSuitesBundle(), getStateBean()));
            }

            for (AbstractTreeNode childNode : children) {
                childNode.setParent(node);
            }
        }
        return children;
    }

    @Override
    @RequiredReadAction
    public boolean isFullyCovered(AbstractTreeNode node) {
        BaseCoverageAnnotator.FileCoverageInfo info =
            node.getValue() instanceof PsiFile file ? myAnnotator.getFileCoverageInfo(file, getSuitesBundle()) : null;
        return info != null && info.partiallyCoveredLineCount == 0 && info.coveredLineCount >= info.totalLineCount;
    }

    private class FilesColumn implements CoverageViewColumn {
        @Override
        public LocalizeValue getHeader() {
            return ExecutionCoverageLocalize.coverageViewColumnFiles();
        }

        @Override
        @RequiredReadAction
        public @Nullable CoverageRatio getValue(AbstractTreeNode node) {
            BaseCoverageAnnotator.DirCoverageInfo info = node.getValue() instanceof PsiDirectory directory
                ? myAnnotator.getDirCoverageInfo(directory, getSuitesBundle())
                : null;
            return info == null ? null : new CoverageRatio(info.coveredFilesCount, info.totalFilesCount);
        }
    }

    private class LinesColumn implements CoverageViewColumn {
        @Override
        public LocalizeValue getHeader() {
            return ExecutionCoverageLocalize.coverageViewColumnLines();
        }

        @Override
        @RequiredReadAction
        public @Nullable CoverageRatio getValue(AbstractTreeNode node) {
            BaseCoverageAnnotator.FileCoverageInfo info = switch (node.getValue()) {
                case PsiDirectory directory -> myAnnotator.getDirCoverageInfo(directory, getSuitesBundle());
                case PsiFile file -> myAnnotator.getFileCoverageInfo(file, getSuitesBundle());
                case null, default -> null;
            };
            return info == null ? null : new CoverageRatio(info.coveredLineCount, info.totalLineCount);
        }
    }
}
