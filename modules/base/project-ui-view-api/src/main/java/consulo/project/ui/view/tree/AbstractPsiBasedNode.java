// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.project.ui.view.tree;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NonNavigatable;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.dumb.IndexNotReadyException;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkManager;
import consulo.codeEditor.CodeInsightColors;
import consulo.component.util.Iconable;
import consulo.language.editor.ui.PopupNavigationUtil;
import consulo.language.icon.IconDescriptor;
import consulo.language.icon.IconDescriptorUpdaters;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.navigation.NavigationItem;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.internal.ProjectViewInternalHelper;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.TreeNode;
import consulo.ui.ex.awt.tree.ValidateableNode;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.VFileProperty;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatus;
import consulo.virtualFileSystem.status.FileStatusManager;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;

/**
 * Class for node descriptors based on PsiElements. Subclasses should define
 * method that extract PsiElement from Value.
 *
 * @param <Value> Value of node descriptor
 */
public abstract class AbstractPsiBasedNode<Value> extends ProjectViewNode<Value> implements ValidateableNode {
    private static final Logger LOG = Logger.getInstance(AbstractPsiBasedNode.class);

    protected AbstractPsiBasedNode(Project project, Value value, ViewSettings viewSettings) {
        super(project, value, viewSettings);
    }

    protected abstract @Nullable PsiElement extractPsiFromValue();

    protected abstract @Nullable Collection<AbstractTreeNode> getChildrenImpl();

    protected abstract void updateImpl(PresentationData data);

    @Override
    @RequiredReadAction
    public final Collection<? extends AbstractTreeNode> getChildren() {
        return ProjectViewInternalHelper.getInstance().disallowTreeLoading(this::doGetChildren);
    }

    @RequiredReadAction
    private Collection<? extends AbstractTreeNode> doGetChildren() {
        PsiElement psiElement = extractPsiFromValue();
        if (psiElement == null) {
            return new ArrayList<>();
        }
        if (!psiElement.isValid()) {
            LOG.error(new IllegalStateException("Node contains invalid PSI: " + "\n" + getClass() + " [" + this + "]" + "\n" + psiElement.getClass() + " [" + psiElement + "]"));
            return Collections.emptyList();
        }

        Collection<AbstractTreeNode> children = getChildrenImpl();
        return children != null ? children : Collections.emptyList();
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        PsiElement psiElement = extractPsiFromValue();
        return psiElement != null && psiElement.isValid();
    }

    protected boolean isMarkReadOnly() {
        TreeNode parent = getParent();
        if (parent == null) {
            return false;
        }
        if (parent instanceof AbstractPsiBasedNode abstractPsiBasedNode) {
            return abstractPsiBasedNode.extractPsiFromValue() instanceof PsiDirectory;
        }

        Object parentValue = parent.getValue();
        return parentValue instanceof PsiDirectory || parentValue instanceof Module;
    }

    @Override
    public FileStatus getFileStatus() {
        return computeFileStatus(getVirtualFileForValue(), Objects.requireNonNull(getProject()));
    }

    protected static FileStatus computeFileStatus(@Nullable VirtualFile virtualFile, Project project) {
        if (virtualFile == null) {
            return FileStatus.NOT_CHANGED;
        }
        return FileStatusManager.getInstance(project).getStatus(virtualFile);
    }

    @RequiredReadAction
    private @Nullable VirtualFile getVirtualFileForValue() {
        PsiElement psiElement = extractPsiFromValue();
        if (psiElement == null) {
            return null;
        }
        return PsiUtilCore.getVirtualFile(psiElement);
    }

    // Should be called in atomic action

    @Override
    public void update(PresentationData data) {
        ProjectViewInternalHelper.getInstance().disallowTreeLoading(() -> doUpdate(data));
    }

    private void doUpdate(PresentationData data) {
        Application.get().runReadAction(() -> {
            if (!validate()) {
                return;
            }

            PsiElement value = extractPsiFromValue();
            LOG.assertTrue(value.isValid());

            int flags = getIconableFlags();

            try {
                Image icon = IconDescriptorUpdaters.getIcon(value, flags);
                data.setIcon(icon);
            }
            catch (IndexNotReadyException ignored) {
            }
            data.setPresentableText(myName);

            try {
                if (isDeprecated()) {
                    data.setAttributesKey(CodeInsightColors.DEPRECATED_ATTRIBUTES);
                }
            }
            catch (IndexNotReadyException ignored) {
            }

            updateImpl(data);
            data.setIcon(patchIcon(myProject, data.getIcon(), getVirtualFile()));

            for (ProjectViewNodeDecorator decorator : ProjectViewNodeDecorator.EP_NAME.getExtensionList(myProject)) {
                decorator.decorate(AbstractPsiBasedNode.this, data);
            }
        });
    }

    public static @Nullable Image patchIcon(Project project, @Nullable Image original, @Nullable VirtualFile file) {
        if (file == null || original == null) {
            return original;
        }

        IconDescriptor iconDescriptor = new IconDescriptor(original);

        Bookmark bookmarkAtFile = BookmarkManager.getInstance(project).findFileBookmark(file);
        if (bookmarkAtFile != null) {
            iconDescriptor.setRightIcon(bookmarkAtFile.getIcon(false));
        }

        if (!file.isWritable()) {
            iconDescriptor.addLayerIcon(PlatformIconGroup.nodesLocked());
        }

        if (file.is(VFileProperty.SYMLINK)) {
            iconDescriptor.addLayerIcon(PlatformIconGroup.nodesSymlink());
        }

        return iconDescriptor.toIcon();
    }

    @Iconable.IconFlags
    protected int getIconableFlags() {
        int flags = 0;
        if (isMarkReadOnly()) {
            flags |= Iconable.ICON_FLAG_READ_STATUS;
        }
        return flags;
    }

    protected boolean isDeprecated() {
        return false;
    }

    @Override
    @RequiredReadAction
    public boolean contains(VirtualFile file) {
        PsiElement psiElement = extractPsiFromValue();
        if (psiElement == null || !psiElement.isValid()) {
            return false;
        }

        PsiFile containingFile = psiElement.getContainingFile();
        if (containingFile == null) {
            return false;
        }
        VirtualFile valueFile = containingFile.getVirtualFile();
        return file.equals(valueFile);
    }

    public @Nullable NavigationItem getNavigationItem() {
        PsiElement psiElement = extractPsiFromValue();
        return psiElement instanceof NavigationItem navigationItem ? navigationItem : null;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            if (!calcNavigateOptions().canNavigate()) {
                return NonNavigatable.INSTANCE;
            }
            boolean requestFocus = request.requestFocus();
            if (requestFocus || request.preserveState()) {
                PopupNavigationUtil.openFileWithPsiElement(extractPsiFromValue(), requestFocus, requestFocus);
                return null;
            }
            return getNavigationItem();
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        NavigationItem item = getNavigationItem();
        return item != null ? item.calcNavigateOptions() : NavigateOptions.NONE;
    }

    protected @Nullable String calcTooltip() {
        return null;
    }

    @Override
    @RequiredReadAction
    public boolean validate() {
        PsiElement psiElement = extractPsiFromValue();
        if (psiElement == null || !psiElement.isValid()) {
            setValue(null);
        }

        return getValue() != null;
    }
}
