// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.skeleton;

/**
 * The look of the skeleton blocks at one moment.
 *
 * @param fadeProgress the fraction of the color ramp from the background to full contrast, from 0 to 1
 * @param opacity      the opacity of the blocks, from 0 to 1
 */
public record EditorSkeletonFrameState(double fadeProgress, double opacity) {
}
