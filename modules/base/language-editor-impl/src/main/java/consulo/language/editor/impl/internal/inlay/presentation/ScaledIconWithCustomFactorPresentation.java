// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.inlay.presentation;

import consulo.language.editor.impl.internal.inlay.InlayTextMetricsStorage;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;

import java.awt.*;

public class ScaledIconWithCustomFactorPresentation extends ScaledIconPresentation {
    private final float iconScaleFactor;

    public ScaledIconWithCustomFactorPresentation(
        InlayTextMetricsStorage metricsStorage,
        boolean isSmall,
        Image icon,
        Component component,
        float iconScaleFactor
    ) {
        super(metricsStorage, isSmall, icon, component);
        this.iconScaleFactor = iconScaleFactor;
    }

    @Override
    @RequiredUIAccess
    public int getHeight() {
        return (int) Math.ceil(super.getHeight() * iconScaleFactor);
    }

    @Override
    @RequiredUIAccess
    protected double getScaleFactor() {
        return super.getScaleFactor() * iconScaleFactor;
    }
}