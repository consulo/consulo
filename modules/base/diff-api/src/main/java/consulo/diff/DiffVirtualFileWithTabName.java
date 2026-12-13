// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff;

import consulo.fileEditor.FileEditor;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface DiffVirtualFileWithTabName {
    @Nullable String getEditorTabName(Project project, List<FileEditor> editors);
}
