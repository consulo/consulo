/*
 * Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 */
package consulo.diff.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.diff.DiffContext;
import consulo.diff.DiffTool;
import consulo.diff.request.DiffRequest;
import org.jspecify.annotations.Nullable;

/**
 * This API allows to use one DiffTool instead of another depending on the context.
 * It can be used instead of {@link consulo.diff.SuppressiveDiffTool} to keep existing tool order intact.
 * <p>
 * Ex: it is possible to override SimpleDiffTool for some requests,
 * without disturbing SimpleDiffTool vs UnifiedDiffTool priority.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface DiffToolSubstitutor {
    @Nullable DiffTool getReplacement(DiffTool tool, DiffContext context, DiffRequest request);
}
