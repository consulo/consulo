// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.language.editor.codeVision.TextCodeVisionEntry;

import java.util.List;

/**
 * An entry restored from the cache: it only shows the text the entry had, a click does nothing.
 * It is replaced by the entry of its provider when the code vision pass is done.
 */
public final class ZombieCodeVisionEntry extends TextCodeVisionEntry {
    public ZombieCodeVisionEntry(String providerId, String longPresentation, String tooltip, String text) {
        super(text, providerId, null, longPresentation, tooltip, List.of());
    }

    @Override
    public String toString() {
        return "ZombieCodeVisionEntry('" + text + "')";
    }
}
