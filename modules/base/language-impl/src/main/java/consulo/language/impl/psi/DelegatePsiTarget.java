/*
 * Copyright 2000-2009 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.language.impl.psi;

import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRunner;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.language.pom.PsiDeclaredTarget;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiTarget;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.util.EditSourceUtil;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * @author peter
 */
public class DelegatePsiTarget implements PsiTarget {
    private final PsiElement myElement;

    public DelegatePsiTarget(PsiElement element) {
        myElement = element.getNavigationElement();
    }

    @RequiredReadAction
    public int getTextOffset() {
        if (this instanceof PsiDeclaredTarget target) {
            TextRange range = target.getNameIdentifierRange();
            if (range != null) {
                return range.getStartOffset() + myElement.getTextRange().getStartOffset();
            }
        }

        return myElement.getTextOffset();
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            int offset = getTextOffset();
            VirtualFile virtualFile = PsiUtilCore.getVirtualFile(myElement);
            if (virtualFile != null && virtualFile.isValid()) {
                return OpenFileDescriptorFactory.getInstance(myElement.getProject()).builder(virtualFile).offset(offset).build();
            }
            return null;
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.of(EditSourceUtil.canNavigate(myElement), EditSourceUtil.canNavigate(myElement));
    }

    @Override
    public final PsiElement getNavigationElement() {
        return myElement;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        DelegatePsiTarget that = (DelegatePsiTarget) o;

        return myElement.equals(that.myElement);
    }

    @Override
    public int hashCode() {
        return myElement.hashCode();
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        return getNavigationElement().isValid();
    }
}