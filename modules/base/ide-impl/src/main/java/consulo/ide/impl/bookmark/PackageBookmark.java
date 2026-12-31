// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.language.psi.PsiDirectory;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.PackageElement;
import consulo.project.ui.view.tree.PackageElementNode;
import consulo.project.ui.view.tree.ViewSettings;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

class PackageBookmark implements Bookmark {
    private final PackageBookmarkProvider myProvider;
    private final PackageElement myElement;

    PackageBookmark(PackageBookmarkProvider provider, PackageElement element) {
        myProvider = provider;
        myElement = element;
    }

    @Override
    public PackageBookmarkProvider getProvider() {
        return myProvider;
    }

    String getName() {
        return myElement.getPackage().getQualifiedName();
    }

    @Nullable String getModule() {
        return myElement.getModule() == null ? null : myElement.getModule().getName();
    }

    boolean isLibrary() {
        return myElement.isLibraryElement();
    }

    @Override
    public Map<String, String> getAttributes() {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("package", getName());
        String module = getModule();
        if (module != null) {
            attributes.put("module", module);
        }
        attributes.put("library", String.valueOf(isLibrary()));
        return attributes;
    }

    @Override
    @RequiredReadAction
    public AbstractTreeNode<?> createNode() {
        return new PackageElementNode(myProvider.getProject(), myElement, ViewSettings.DEFAULT);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return myElement.getPackage().calcNavigateOptions();
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return myElement.getPackage().navigateAsync();
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, myElement);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof PackageBookmark that && that.myProvider.equals(myProvider) && that.myElement.equals(myElement);
    }

    @Override
    public String toString() {
        return "PackageBookmark(package=" + getName() + ",module=" + getModule() + ",library=" + isLibrary() + ",provider=" + myProvider + ")";
    }
}
