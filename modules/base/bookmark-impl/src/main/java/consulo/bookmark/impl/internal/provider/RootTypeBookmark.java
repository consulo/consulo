// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.language.scratch.RootType;
import consulo.language.scratch.ScratchFileService;
import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

class RootTypeBookmark implements Bookmark {
    private final RootTypeBookmarkProvider myProvider;
    private final RootType myType;

    RootTypeBookmark(RootTypeBookmarkProvider provider, RootType type) {
        myProvider = provider;
        myType = type;
    }

    @Override
    public RootTypeBookmarkProvider getProvider() {
        return myProvider;
    }

    RootType getType() {
        return myType;
    }

    @Nullable VirtualFile getFile() {
        return LocalFileSystem.getInstance().findFileByPath(ScratchFileService.getInstance().getRootPath(myType));
    }

    @Override
    public Map<String, String> getAttributes() {
        return Map.of("root.type.id", myType.getId());
    }

    @Override
    @RequiredReadAction
    public RootTypeNode createNode() {
        return new RootTypeNode(myProvider.getProject(), this);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        VirtualFile file = getFile();
        return !myProvider.getProject().isDisposed() && file != null && file.isValid() ? NavigateOptions.NAVIGATE : NavigateOptions.NONE;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            VirtualFile file = getFile();
            return file == null ? null : OpenFileDescriptorFactory.getInstance(myProvider.getProject()).newBuilder(file).build();
        });
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, myType);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof RootTypeBookmark that && that.myProvider.equals(myProvider) && that.myType.equals(myType);
    }

    @Override
    public String toString() {
        return "ScratchBookmark(module=" + myType.getId() + ",provider=" + myProvider + ")";
    }
}
