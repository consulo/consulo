// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

/**
 * Overrides for a single file what is done with its spaces and its last line when it is saved.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface TrailingSpacesOptionsProvider {
    /**
     * @return the options of the file, {@code null} if there is nothing to override. The first provider which has options for the file is
     * used
     */
    @Nullable Options getOptions(Project project, VirtualFile file);

    /**
     * {@code null} leaves an option as it is in the settings of the editor.
     */
    interface Options {
        default @Nullable Boolean getStripTrailingSpaces() {
            return null;
        }

        default @Nullable Boolean getEnsureNewLineAtEOF() {
            return null;
        }

        default @Nullable Boolean getChangedLinesOnly() {
            return null;
        }

        default @Nullable Boolean getKeepTrailingSpacesOnCaretLine() {
            return null;
        }
    }
}
