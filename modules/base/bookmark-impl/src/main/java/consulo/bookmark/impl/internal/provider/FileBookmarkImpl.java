// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.FileNode;
import consulo.bookmark.impl.internal.ui.tree.FolderNode;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

public class FileBookmarkImpl implements FileBookmark {
    private final LineBookmarkProvider myProvider;
    private final OpenFileDescriptor myDescriptor;

    public FileBookmarkImpl(LineBookmarkProvider provider, VirtualFile file) {
        myProvider = provider;
        myDescriptor = OpenFileDescriptorFactory.getInstance(provider.getProject()).newBuilder(file).build();
    }

    @Override
    public LineBookmarkProvider getProvider() {
        return myProvider;
    }

    public OpenFileDescriptor getDescriptor() {
        return myDescriptor;
    }

    @Override
    public VirtualFile getFile() {
        return myDescriptor.getFile();
    }

    @Override
    public Map<String, String> getAttributes() {
        return Map.of("url", getFile().getUrl());
    }

    @Override
    @RequiredReadAction
    public BookmarkNode<FileBookmark> createNode() {
        return getFile().isDirectory() ? new FolderNode(myProvider.getProject(), this) : new FileNode(myProvider.getProject(), this);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        boolean canNavigate = !myProvider.getProject().isDisposed() && myDescriptor.calcNavigateOptions().canNavigate();
        return NavigateOptions.of(canNavigate, canNavigate && !getFile().isDirectory());
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return myDescriptor.navigateAsync();
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, getFile());
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof FileBookmarkImpl that && that.myProvider.equals(myProvider) && that.getFile().equals(getFile());
    }

    @Override
    public String toString() {
        return "FileBookmarkImpl(file=" + getFile() + ",provider=" + myProvider + ")";
    }
}
