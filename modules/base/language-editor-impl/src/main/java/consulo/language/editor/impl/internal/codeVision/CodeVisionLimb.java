// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.language.editor.codeVision.CodeVisionAnchorKind;
import consulo.language.editor.codeVision.CodeVisionEntry;
import consulo.language.editor.codeVision.TextCodeVisionEntry;

/**
 * @param offset the offset of the inlay which shows the entry
 * @param anchor where the inlay is: above the line of the offset or at the end of it
 */
record CodeVisionLimb(
    int offset,
    CodeVisionAnchorKind anchor,
    String providerId,
    String longPresentation,
    String text,
    String tooltip
) {
    static CodeVisionLimb create(int offset, CodeVisionAnchorKind anchor, CodeVisionEntry entry) {
        return new CodeVisionLimb(
            offset,
            anchor,
            entry.providerId,
            entry.longPresentation,
            entry instanceof TextCodeVisionEntry textEntry ? textEntry.text : entry.longPresentation,
            entry.tooltip
        );
    }

    ZombieCodeVisionEntry asEntry() {
        return new ZombieCodeVisionEntry(providerId, longPresentation, tooltip, text);
    }
}
