/*
 * Copyright 2000-2017 JetBrains s.r.o.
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

package consulo.language.editor.util;

import consulo.ui.event.ComponentEvent;
import consulo.annotation.access.RequiredReadAction;
import java.util.concurrent.CompletableFuture;
import consulo.application.ui.UISettings;
import consulo.codeEditor.Editor;
import consulo.fileEditor.*;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

import org.jspecify.annotations.Nullable;

public class EditorHelper {
  public static <T extends PsiElement> void openFilesInEditor(T[] elements) {
    int limit = UISettings.getInstance().getEditorTabLimit();
    int max = Math.min(limit, elements.length);
    for (int i = 0; i < max; i++) {
      openInEditorAsync(elements[i], true);
    }
  }

  /**
   * Starts opening the file of the element, and returns at once.
   *
   * @return the text editor of the file, {@code null} when it has none
   */
  public static CompletableFuture<@Nullable Editor> openInEditorAsync(PsiElement element) {
    return openInEditorAsync(element, (ComponentEvent<?>) null);
  }

  /**
   * @param event the UI event the open comes from, when there is one
   */
  public static CompletableFuture<@Nullable Editor> openInEditorAsync(PsiElement element, @Nullable ComponentEvent<?> event) {
    return openInEditorAsync(element, true, event).thenApply(editor -> editor instanceof TextEditor textEditor ? textEditor.getEditor() : null);
  }

  /**
   * Starts opening the file of the element, and returns at once.
   *
   * @return the selected editor of the file, {@code null} when it was not opened
   */
  @RequiredReadAction
  public static CompletableFuture<@Nullable FileEditor> openInEditorAsync(PsiElement element, boolean switchToText) {
    return openInEditorAsync(element, switchToText, null);
  }

  /**
   * Starts opening the file of the element, and returns at once.
   *
   * @param event the UI event the open comes from, when there is one
   * @return the selected editor of the file, {@code null} when it was not opened
   */
  @RequiredReadAction
  public static CompletableFuture<@Nullable FileEditor> openInEditorAsync(
    PsiElement element,
    boolean switchToText,
    @Nullable ComponentEvent<?> event
  ) {
    PsiFile file;
    int offset;
    if (element instanceof PsiFile) {
      file = (PsiFile)element;
      offset = -1;
    }
    else {
      file = element.getContainingFile();
      offset = element.getTextOffset();
    }
    if (file == null) return CompletableFuture.completedFuture(null);
    VirtualFile virtualFile = file.getVirtualFile();
    if (virtualFile == null) return CompletableFuture.completedFuture(null);
    OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(element.getProject()).builder(virtualFile).offset(offset).build();
    Project project = element.getProject();
    FileEditorManager manager = FileEditorManager.getInstance(project);
    CompletableFuture<?> opened = offset == -1 && !switchToText
      ? manager.openEditorAsync(descriptor, false, event)
      : manager.openTextEditorAsync(descriptor, false, event);
    return opened.thenApply(ignored -> project.isDisposed() ? null : manager.getSelectedEditor(virtualFile));
  }
}
