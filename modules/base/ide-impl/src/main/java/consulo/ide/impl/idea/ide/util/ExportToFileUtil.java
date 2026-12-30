/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.ide.impl.idea.ide.util;

import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.ide.localize.IdeLocalize;
import consulo.logging.Logger;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ExporterToTextFile;
import consulo.ui.ex.dialog.DialogService;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CompletableFuture;

/**
 * Shows the text of an exporter and writes it to a file.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public class ExportToFileUtil {
    private static final Logger LOG = Logger.getInstance(ExportToFileUtil.class);

    private static final OpenOption[] OVERWRITE = {
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING,
        StandardOpenOption.WRITE
    };
    private static final OpenOption[] APPEND = {StandardOpenOption.CREATE, StandardOpenOption.APPEND};

    private ExportToFileUtil() {
    }

    @RequiredUIAccess
    public static void export(Project project, ExporterToTextFile exporter) {
        ExportToTextFileDialogDescriptor descriptor = new ExportToTextFileDialogDescriptor(project, exporter);
        project.getApplication().getInstance(DialogService.class)
            .build(project, descriptor)
            .showAsync()
            .whenCompleteAsync((value, error) -> {
                if (error == null && !project.isDisposed()) {
                    exportTextToFile(project, exporter, descriptor.getFilePath(), descriptor.getText());
                }
            }, project.getUIAccess());
    }

    private static void exportTextToFile(Project project, ExporterToTextFile exporter, String filePath, String text) {
        Path file;
        try {
            file = Path.of(filePath);
        }
        catch (InvalidPathException e) {
            showWriteError(project, filePath);
            return;
        }

        CompletableFuture
            .supplyAsync(() -> Files.exists(file), AppExecutorUtil.getAppExecutorService())
            .thenComposeAsync(
                exists -> exists ? askHowToWrite(project, filePath) : CompletableFuture.completedFuture(OVERWRITE),
                project.getUIAccess()
            )
            .thenApplyAsync(options -> options != null && write(file, text, options), AppExecutorUtil.getAppExecutorService())
            .whenCompleteAsync((written, error) -> {
                if (error != null) {
                    LOG.warn(error);
                    showWriteError(project, filePath);
                }
                else if (written) {
                    exporter.exportedTo(filePath);
                }
            }, project.getUIAccess());
    }

    private static boolean write(Path file, String text, OpenOption[] options) {
        try {
            boolean append = options == APPEND;
            Files.writeString(file, append ? System.lineSeparator() + text : text, StandardCharsets.UTF_8, options);
            return true;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @return null when it is cancelled
     */
    private static CompletableFuture<OpenOption @Nullable []> askHowToWrite(Project project, String filePath) {
        return MessageBoxBuilder.<OpenOption @Nullable []>create()
            .asWarning()
            .title(IdeLocalize.titleWarning())
            .text(IdeLocalize.errorTextFileAlreadyExists(filePath))
            .button(MessageButtonRole.YES, IdeLocalize.actionOverwrite(), OVERWRITE)
            .asDefaultButton()
            .button(MessageButtonRole.NO, IdeLocalize.actionAppend(), APPEND)
            .button(MessageButtonRole.CANCEL, () -> null)
            .asExitButton()
            .showAsync(project);
    }

    private static void showWriteError(Project project, String filePath) {
        MessageBoxes.okError(IdeLocalize.errorWritingToFile(filePath)).title(CommonLocalize.titleError()).showAsync(project);
    }
}
