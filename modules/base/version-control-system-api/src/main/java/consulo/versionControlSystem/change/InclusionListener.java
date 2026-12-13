// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.change;

import java.util.EventListener;

public interface InclusionListener extends EventListener {
    void inclusionChanged();
}
