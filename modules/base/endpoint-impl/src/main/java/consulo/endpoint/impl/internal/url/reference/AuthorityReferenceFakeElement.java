// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.endpoint.impl.internal.url.reference;

import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRunner;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.endpoint.url.reference.UrlSegmentReferenceTarget;
import consulo.endpoint.util.CommonFakeNavigatablePomTarget;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

public class AuthorityReferenceFakeElement extends CommonFakeNavigatablePomTarget implements UrlSegmentReferenceTarget {
    private final @Nullable Runnable myCustomNavigate;

    public AuthorityReferenceFakeElement(Project project, AuthorityPomTarget unifiedPomTarget, @Nullable Runnable customNavigate) {
        super(project, unifiedPomTarget);
        myCustomNavigate = customNavigate;
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        NavigateOptions options = super.calcNavigateOptions();
        return NavigateOptions.of(options.canNavigate(), myCustomNavigate != null || options.canNavigateToSource());
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            if (myCustomNavigate != null) {
                myCustomNavigate.run();
                return null;
            }

            return () -> super.navigateAsync();
        });
    }
}
