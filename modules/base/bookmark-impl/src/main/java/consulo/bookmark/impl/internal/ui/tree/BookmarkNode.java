// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.ui.tree;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.UserHomeFileUtil;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarkGroup;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.impl.internal.ui.BookmarksView;
import consulo.fileEditor.VfsPresentationUtil;
import consulo.language.icon.IconDescriptorUpdaters;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiFileSystemItem;
import consulo.language.psi.PsiUtilCore;
import consulo.language.scratch.RootType;
import consulo.language.scratch.ScratchFileService;
import consulo.module.content.ProjectFileIndex;
import consulo.module.content.ProjectRootManager;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.BaseProjectViewDirectoryHelper;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.project.ui.view.tree.ViewSettings;
import consulo.ui.color.ColorValue;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.image.Image;
import consulo.ui.image.ImageEffects;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public abstract class BookmarkNode<B extends Bookmark> extends ProjectViewNode<B> {
    private @Nullable BookmarkGroup myBookmarkGroup;

    protected BookmarkNode(Project project, B bookmark) {
        super(project, bookmark, ViewSettings.DEFAULT);
    }

    public @Nullable BookmarksView getBookmarksView() {
        RootNode root = parentRootNode(this);
        return root == null ? null : root.getValue();
    }

    static @Nullable RootNode parentRootNode(@Nullable AbstractTreeNode<?> node) {
        for (Object it = node; it instanceof AbstractTreeNode<?> treeNode; it = treeNode.getParent()) {
            if (it instanceof RootNode rootNode) {
                return rootNode;
            }
        }
        return null;
    }

    static @Nullable FolderNode parentFolderNode(@Nullable AbstractTreeNode<?> node) {
        for (Object it = node; it instanceof AbstractTreeNode<?> treeNode; it = treeNode.getParent()) {
            if (it instanceof FolderNode folderNode) {
                return folderNode;
            }
        }
        return null;
    }

    private @Nullable BookmarkType getBookmarkType() {
        return BookmarksManager.getInstance(myProject).getType(getValue());
    }

    public @Nullable String getBookmarkDescription() {
        String description = myBookmarkGroup == null ? null : myBookmarkGroup.getDescription(getValue());
        return description == null || description.isBlank() ? null : description;
    }

    public @Nullable BookmarkGroup getBookmarkGroup() {
        return myBookmarkGroup;
    }

    public void setBookmarkGroup(@Nullable BookmarkGroup bookmarkGroup) {
        myBookmarkGroup = bookmarkGroup;
    }

    @Override
    public boolean canRepresent(Object element) {
        VirtualFile file = getVirtualFile();
        return file != null && file.equals(element);
    }

    @Override
    public boolean contains(VirtualFile file) {
        VirtualFile virtualFile = getVirtualFile();
        return virtualFile != null && VirtualFileUtil.isAncestor(virtualFile, file, true);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return getValue().calcNavigateOptions();
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return getValue().navigateAsync();
    }

    @Override
    @RequiredReadAction
    protected @Nullable ColorValue computeBackgroundColor() {
        VirtualFile file = getVirtualFile();
        return file == null ? null : VfsPresentationUtil.getFileBackgroundColor(myProject, file);
    }

    protected Image wrapIcon(@Nullable Image icon) {
        BookmarkType type = getBookmarkType();
        if (icon == null) {
            return (type == null ? BookmarkType.DEFAULT : type).getIcon();
        }
        return type == null || type == BookmarkType.DEFAULT ? icon : ImageEffects.appendRight(type.getIcon(), icon);
    }

    @RequiredReadAction
    protected @Nullable Image findFileIcon() {
        PsiFileSystemItem item = PsiUtilCore.findFileSystemItem(myProject, getVirtualFile());
        return item == null ? null : IconDescriptorUpdaters.getIcon(item, 0);
    }

    @Override
    @RequiredReadAction
    protected void update(PresentationData presentation) {
        VirtualFile file = getVirtualFile();
        if (file == null) {
            return;
        }
        presentation.setIcon(wrapIcon(findFileIcon()));
        addTextTo(presentation, file, 0);
    }

    @RequiredReadAction
    protected void addTextTo(PresentationData presentation, VirtualFile file, int line) {
        VirtualFile parent = file.getParent();
        addTextTo(presentation, file.getPresentableName(), parent == null ? null : getRelativePath(parent), line);
    }

    protected void addTextTo(PresentationData presentation, String name, @Nullable String location, int line) {
        String description = getBookmarkDescription();
        if (description == null) {
            presentation.setPresentableText(name); // configure speed search
            presentation.addText(name, SimpleTextAttributes.REGULAR_ATTRIBUTES);
        }
        else {
            presentation.setPresentableText(description + " " + name); // configure speed search
            presentation.addText(description + "  ", SimpleTextAttributes.REGULAR_ATTRIBUTES);
            presentation.addText(name, SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
        if (line > 0) {
            presentation.addText(" :" + line, SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
        if (location != null) {
            presentation.addText(description == null ? "  " + location : "  (" + location + ")", SimpleTextAttributes.GRAYED_ATTRIBUTES);
        }
    }

    @RequiredReadAction
    private @Nullable String getRelativePath(VirtualFile file) {
        if (myProject.isDisposed()) {
            return null;
        }
        ProjectFileIndex index = ProjectRootManager.getInstance(myProject).getFileIndex();
        if (index.getModuleForFile(file, false) == null) {
            return computeExternalLocation(file);
        }
        VirtualFile root = file;
        while (root.getParent() != null && index.getModuleForFile(root.getParent(), false) != null) {
            root = root.getParent();
        }
        return file.equals(root) ? null : VirtualFileUtil.getRelativePath(file, root);
    }

    private String computeExternalLocation(VirtualFile file) {
        ScratchPresentation scratch = computeScratchPresentation(myProject, file);
        return scratch != null ? scratch.name() : UserHomeFileUtil.getLocationRelativeToUserHome(file.getPresentableUrl());
    }

    record ScratchPresentation(String name, @Nullable Image icon) {
    }

    static @Nullable ScratchPresentation computeScratchPresentation(Project project, VirtualFile file) {
        RootType type = ScratchFileService.findRootType(file);
        if (type == null) {
            return null;
        }
        String root = ScratchFileService.getInstance().getRootPath(type);
        if (file.getPath().equals(root)) {
            String name = type.getDisplayName();
            return name == null ? null : new ScratchPresentation(name, PlatformIconGroup.nodesFolder());
        }
        if (file.getParent() != null && file.getParent().getPath().equals(root)) {
            String name = type.substituteName(project, file);
            return name == null ? null : new ScratchPresentation(name, type.substituteIcon(project, file));
        }
        return null;
    }

    @RequiredReadAction
    protected Collection<AbstractTreeNode> computeDirectoryChildren() {
        return computeDirectoryChildren(myProject, getVirtualFile(), getSettings());
    }

    @RequiredReadAction
    private static Collection<AbstractTreeNode> computeDirectoryChildren(
        Project project,
        @Nullable VirtualFile virtualFile,
        ViewSettings settings
    ) {
        if (!(PsiUtilCore.findFileSystemItem(project, virtualFile) instanceof PsiDirectory directory)) {
            return List.of();
        }
        if (ProjectRootManager.getInstance(project).getFileIndex().getModuleForFile(directory.getVirtualFile(), false) != null) {
            return BaseProjectViewDirectoryHelper.getDirectoryChildren(directory, settings, true);
        }
        RootType type = RootType.forFile(directory.getVirtualFile());
        List<AbstractTreeNode> result = new ArrayList<>();
        for (VirtualFile child : directory.getVirtualFile().getChildren()) {
            if (type == null || !type.isIgnored(project, child)) {
                PsiFileSystemItem item = PsiUtilCore.findFileSystemItem(project, child);
                if (item != null) {
                    result.add(new FileSystemNode(item, settings));
                }
            }
        }
        return result;
    }

    private static class FileSystemNode extends ProjectViewNode<PsiFileSystemItem> {
        private FileSystemNode(PsiFileSystemItem fileSystemItem, ViewSettings settings) {
            super(fileSystemItem.getProject(), fileSystemItem, settings);
        }

        @Override
        public boolean canRepresent(Object element) {
            return getVirtualFile().equals(element);
        }

        @Override
        public boolean contains(VirtualFile file) {
            return VirtualFileUtil.isAncestor(getVirtualFile(), file, true);
        }

        @Override
        public VirtualFile getVirtualFile() {
            return getValue().getVirtualFile();
        }

        @Override
        @RequiredReadAction
        public Collection<AbstractTreeNode> getChildren() {
            return getVirtualFile().isDirectory() ? computeDirectoryChildren(myProject, getVirtualFile(), getSettings()) : List.of();
        }

        @Override
        @RequiredReadAction
        protected void update(PresentationData presentation) {
            VirtualFile file = getVirtualFile();
            ScratchPresentation scratch = computeScratchPresentation(myProject, file);
            presentation.setIcon(scratch != null && scratch.icon() != null ? scratch.icon() : IconDescriptorUpdaters.getIcon(getValue(), 0));
            presentation.setPresentableText(scratch != null ? scratch.name() : file.getPresentableName());
        }
    }
}
