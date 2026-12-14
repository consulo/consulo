/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.impl.psi.path;

import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.document.util.TextRange;
import consulo.language.impl.psi.FakePsiElement;
import consulo.language.psi.ContributedReferenceHost;
import consulo.language.psi.HintedReferenceHost;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiExternalReferenceHost;
import consulo.language.psi.PsiReferenceBase;
import consulo.language.psi.SyntheticElement;
import consulo.localize.LocalizeValue;
import consulo.platform.Platform;

import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * @author Eugene.Kudelevsky
 */
public class WebReference extends PsiReferenceBase<PsiElement> {
    private final @Nullable String myUrl;
    private boolean myHighlight = true;

    public WebReference(PsiElement element) {
        this(element, (String) null);
    }

    public WebReference(PsiElement element, @Nullable String url) {
        super(element, true);
        myUrl = url;
    }

    public WebReference(PsiElement element, TextRange textRange) {
        this(element, textRange, null);
    }

    public WebReference(PsiElement element, TextRange textRange, @Nullable String url) {
        super(element, textRange, true);
        myUrl = url;
    }

    public boolean getHighlight() {
        return myHighlight;
    }

    public void setHighlight(boolean highlight) {
        myHighlight = highlight;
    }

    public boolean isHttpRequestTarget() {
        return true;
    }

    @Override
    @RequiredReadAction
    public PsiElement resolve() {
        return new MyFakePsiElement();
    }

    public String getUrl() {
        return myUrl != null ? myUrl : getValue();
    }

    @Override
    @RequiredReadAction
    public Object[] getVariants() {
        return EMPTY_ARRAY;
    }

    public class MyFakePsiElement extends FakePsiElement implements SyntheticElement {
        @Override
        public PsiElement getParent() {
            return myElement;
        }

        @Override
        public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
            return Navigatable.uiNavigation(request -> {
                Platform.current().openInBrowser(getUrl());
            });
        }

        @Override
        public LocalizeValue getPresentableText() {
            return LocalizeValue.of(getUrl());
        }

        @Override
        @RequiredReadAction
        public @Nullable String getName() {
            return getUrl();
        }

        @Override
        @RequiredReadAction
        public TextRange getTextRange() {
            TextRange rangeInElement = getRangeInElement();
            TextRange elementRange = myElement.getTextRange();
            return rangeInElement.shiftRight(elementRange.getStartOffset());
        }
    }

    /**
     * Optimization method to greatly reduce frequency of potentially expensive {@link PsiElement#getReferences()} calls
     * @return true if the element is able to contain WebReference
     */
    public static boolean isWebReferenceWorthy(PsiElement element) {
        return element instanceof HintedReferenceHost
            || element instanceof ContributedReferenceHost
            || element instanceof PsiExternalReferenceHost;
    }
}
