// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.endpoint.impl.internal.util;

import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.endpoint.util.SimpleNamePomTarget;
import consulo.language.pom.PomTarget;
import consulo.localize.LocalizeValue;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

class DelegateSimpleNamePomTarget extends SimpleNamePomTarget {
    private final PomTarget myDelegate;
    private final @Nullable Image myIcon;
    private final LocalizeValue myTypeName;

    DelegateSimpleNamePomTarget(PomTarget delegate, String name, @Nullable Image icon, LocalizeValue typeName) {
        super(name);
        myDelegate = delegate;
        myIcon = icon;
        myTypeName = typeName;
    }

    PomTarget getDelegate() {
        return myDelegate;
    }

    @Nullable Image getIcon() {
        return myIcon;
    }

    LocalizeValue getTypeName() {
        return myTypeName;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            return myDelegate;
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return myDelegate.calcNavigateOptions();
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }
        if (!super.equals(other)) {
            return false;
        }

        DelegateSimpleNamePomTarget that = (DelegateSimpleNamePomTarget) other;

        return myDelegate.equals(that.myDelegate);
    }

    @Override
    public int hashCode() {
        int result = super.hashCode();
        result = 31 * result + myDelegate.hashCode();
        return result;
    }
}
