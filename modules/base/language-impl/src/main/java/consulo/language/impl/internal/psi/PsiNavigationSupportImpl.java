// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.psi;

import consulo.util.dataholder.Key;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.util.concurrent.coroutine.step.CallSubroutine;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NonNavigatable;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.language.psi.stub.ModuleAwareIndexOptions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.language.pom.PomTargetPsiElement;
import consulo.language.psi.*;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationUtil;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.virtualFileSystem.VFileProperty;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Singleton;

/**
 * @author yole
 */
@Singleton
@ServiceImpl
public class PsiNavigationSupportImpl implements PsiNavigationSupport {
    private static final Key<Navigatable> NAVIGATION_TARGET = Key.create("psi.navigation.target");

    @RequiredReadAction
    @Override
    public @Nullable Navigatable getDescriptor(PsiElement element) {
        if (!canNavigate(element)) {
            return null;
        }

        if (element instanceof PomTargetPsiElement) {
            return ((PomTargetPsiElement) element).getTarget();
        }

        PsiElement navigationElement = element.getNavigationElement();
        if (navigationElement instanceof PomTargetPsiElement) {
            return ((PomTargetPsiElement) navigationElement).getTarget();
        }

        int offset = navigationElement instanceof PsiFile ? -1 : navigationElement.getTextOffset();
        VirtualFile virtualFile = ModuleAwareIndexOptions.physicalFileOfVariantCopy(navigationElement);
        if (virtualFile == null) {
            virtualFile = PsiUtilCore.getVirtualFile(navigationElement);
        }
        if (virtualFile == null || !virtualFile.isValid()) {
            return null;
        }

        OpenFileDescriptorFactory.Builder builder = OpenFileDescriptorFactory.getInstance(navigationElement.getProject()).newBuilder(virtualFile);
        builder.offset(offset);
        builder.useCurrentWindow(NavigationUtil.USE_CURRENT_WINDOW.isIn(navigationElement));
        return builder.build();
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync(PsiElement element) {
        return Coroutine.first(ReadLock.<NavigationRequest, NavigationRequest>apply((request, continuation) -> {
                continuation.putUserData(NAVIGATION_TARGET, element.isValid() ? getDescriptor(element) : null);
                return request;
            }))
            .then(CallSubroutine.call(continuation -> {
                Navigatable target = continuation.getUserData(NAVIGATION_TARGET);
                return (target == null ? NonNavigatable.INSTANCE : target).navigateAsync();
            }));
    }

    @RequiredReadAction
    @Override
    public boolean canNavigate(@Nullable PsiElement element) {
        if (element == null || !element.isValid()) {
            return false;
        }

        VirtualFile file = PsiUtilCore.getVirtualFile(element.getNavigationElement());
        return file != null && file.isValid() && !file.is(VFileProperty.SPECIAL) && !VirtualFileUtil.isBrokenLink(file);
    }
}
