// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.endpoint.impl.internal.url.reference;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.endpoint.url.reference.UrlPathReference;
import consulo.endpoint.url.reference.UrlSegmentReference;
import consulo.endpoint.url.reference.UrlSegmentReferenceTarget;
import consulo.endpoint.util.CommonFakeNavigatablePomTarget;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

public class UrlTargetInfoFakeElement extends CommonFakeNavigatablePomTarget implements UrlSegmentReferenceTarget {
    private final UrlPathReferenceUnifiedPomTarget myUnifiedPomTarget;
    private final @Nullable UrlPathReference myReference;
    private final boolean myForceFindUsages;

    public UrlTargetInfoFakeElement(
        Project project,
        UrlPathReferenceUnifiedPomTarget unifiedPomTarget,
        @Nullable UrlPathReference reference,
        boolean forceFindUsages
    ) {
        super(project, unifiedPomTarget);
        myUnifiedPomTarget = unifiedPomTarget;
        myReference = reference;
        myForceFindUsages = forceFindUsages;
    }

    @Override
    @RequiredReadAction
    public @Nullable UrlPathReference getReference() {
        return myReference;
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        NavigateOptions options = super.calcNavigateOptions();
        boolean customNavigate = myReference != null && myReference.getCustomNavigate() != null;
        return NavigateOptions.of(options.canNavigate(), customNavigate || options.canNavigateToSource());
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            @Nullable Consumer<UrlSegmentReference> customNavigate = myReference != null ? myReference.getCustomNavigate() : null;
            if (customNavigate != null) {
                customNavigate.accept(myReference);
                return null;
            }

            if (myForceFindUsages) {
                showFindUsages();
                return null;
            }

            if (myUnifiedPomTarget.calcNavigateOptions().canNavigate()) {
                return myUnifiedPomTarget;
            }
            else {
                return () -> super.navigateAsync();
            }
        });
    }
}
