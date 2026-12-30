/*
 * Copyright 2000-2017 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 */
package consulo.ui.ex.action;

import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

public interface ExporterToTextFile {
  /**
   * The options of the export, shown above the text.
   *
   * @param settingsChanged to be run when the text has to be made again
   * @return null if there are none
   */
  @RequiredUIAccess
  default @Nullable Component createSettingsEditor(@RequiredUIAccess Runnable settingsChanged, Disposable uiDisposable) {
    return null;
  }

  @RequiredUIAccess
  String getReportText();

  String getDefaultFilePath();

  default void exportedTo(String filePath) {
  }

  boolean canExport();
}
