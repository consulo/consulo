// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.ui;

import consulo.proxy.EventDispatcher;
import consulo.versionControlSystem.change.InclusionListener;
import consulo.versionControlSystem.change.InclusionModel;

public abstract class BaseInclusionModel implements InclusionModel {
    private final EventDispatcher<InclusionListener> myInclusionEventDispatcher = EventDispatcher.create(InclusionListener.class);

    @Override
    public void addInclusionListener(InclusionListener listener) {
        myInclusionEventDispatcher.addListener(listener);
    }

    @Override
    public void removeInclusionListener(InclusionListener listener) {
        myInclusionEventDispatcher.removeListener(listener);
    }

    protected void fireInclusionChanged() {
        myInclusionEventDispatcher.getMulticaster().inclusionChanged();
    }
}
