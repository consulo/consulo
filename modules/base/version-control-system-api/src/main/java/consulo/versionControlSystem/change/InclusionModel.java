// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.change;

import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ThreeState;

import java.util.Collection;
import java.util.Set;

public interface InclusionModel {
    Set<Object> getInclusion();

    ThreeState getInclusionState(Object item);

    boolean isInclusionEmpty();

    /**
     * Modifications are allowed from UI thread only
     */
    @RequiredUIAccess
    void addInclusion(Collection<?> items);

    @RequiredUIAccess
    void removeInclusion(Collection<?> items);

    @RequiredUIAccess
    void setInclusion(Collection<?> items);

    @RequiredUIAccess
    void retainInclusion(Collection<?> items);

    @RequiredUIAccess
    void clearInclusion();

    void addInclusionListener(InclusionListener listener);

    void removeInclusionListener(InclusionListener listener);
}
