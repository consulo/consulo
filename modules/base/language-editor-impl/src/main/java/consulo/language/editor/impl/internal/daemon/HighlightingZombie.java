// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.internal.zombie.LimbedZombie;

import java.util.List;

final class HighlightingZombie extends LimbedZombie<HighlightingLimb> {
    HighlightingZombie(List<HighlightingLimb> highlighters) {
        super(highlighters);
    }
}
