/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

package consulo.language.psi.util;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiNavigationSupport;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationItem;
import consulo.navigation.NavigationUtil;
import org.jspecify.annotations.Nullable;

public class EditSourceUtil {
    private EditSourceUtil() {
    }

    @RequiredReadAction
    @Deprecated
    @DeprecationInfo("Use PsiNavigationSupport")
    public static @Nullable Navigatable getDescriptor(PsiElement element) {
        return PsiNavigationSupport.getInstance().getDescriptor(element);
    }

    @RequiredReadAction
    @Deprecated
    @DeprecationInfo("Use PsiNavigationSupport")
    public static boolean canNavigate(PsiElement element) {
        return PsiNavigationSupport.getInstance().canNavigate(element);
    }

    public static void navigate(NavigationItem item, boolean requestFocus, boolean useCurrentWindow) {
        NavigationUtil.navigate(item instanceof PsiElement element ? element.getProject() : null, item, requestFocus, useCurrentWindow);
    }
}