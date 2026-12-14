// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.navigationBar.impl.internal;

import consulo.navigation.NavigationRequest;
import consulo.ui.event.ComponentEvent;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.component.util.pointer.Pointer;
import consulo.language.editor.util.IdeView;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.navigation.Navigatable;
import consulo.navigationBar.NavBarItem;
import consulo.navigationBar.internal.NavBarInternal;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

class NavBarIdeView implements IdeView {
    private final List<Pointer<? extends NavBarItem>> mySelection;

    NavBarIdeView(List<Pointer<? extends NavBarItem>> selection) {
        mySelection = selection;
    }

    @Override
    @RequiredUIAccess
    public PsiDirectory[] getDirectories() {
        List<PsiDirectory> result = new ArrayList<>();
        for (Pointer<? extends NavBarItem> pointer : mySelection) {
            NavBarItem item = pointer.dereference();
            if (item != null) {
                result.addAll(NavBarItemUtil.psiDirectories(item));
            }
        }
        return result.toArray(PsiDirectory.EMPTY_ARRAY);
    }

    @Override
    @RequiredUIAccess
    public @Nullable PsiDirectory getOrChooseDirectory() {
        NavBarInternal navBarInternal = Application.get().getInstance(NavBarInternal.class);
        return (PsiDirectory) navBarInternal.getOrChooseDirectory(this);
    }

    @Override
    @RequiredUIAccess
    public void selectElement(PsiElement element, @Nullable ComponentEvent<?> event) {
        if (element instanceof Navigatable navigatable && navigatable.calcNavigateOptions().canNavigate()) {
            NavigationRunner.navigate(navigatable, NavigationRequest.of(element.getProject(), true).withEvent(event));
        }
    }
}
