// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.psi;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.File;

/**
 * @author yole
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface PsiNavigationSupport {
    public static PsiNavigationSupport getInstance() {
        return Application.get().getInstance(PsiNavigationSupport.class);
    }

    @RequiredReadAction
    @Nullable Navigatable getDescriptor(PsiElement element);

    
    @Deprecated
    default Navigatable createNavigatable(Project project, VirtualFile vFile, int offset) {
        return OpenFileDescriptorFactory.getInstance(project).newBuilder(vFile).offset(offset).build();
    }

    /**
     * A coroutine which navigates to the element; it is not started by this call. Where the element is - its file and
     * offset - is read in background, under a read lock.
     */
    Coroutine<NavigationRequest, NavigationResult> navigateAsync(PsiElement element);

    @RequiredReadAction
    boolean canNavigate(@Nullable PsiElement element);

    @Deprecated
    @RequiredUIAccess
    default void openDirectoryInSystemFileManager(File file) {
        Platform.current().openDirectoryInFileManager(file, UIAccess.current());
    }
}
