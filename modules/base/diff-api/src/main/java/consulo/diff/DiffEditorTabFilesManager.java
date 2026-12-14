package consulo.diff;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.fileEditor.FileEditor;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@ServiceAPI(ComponentScope.PROJECT)
public interface DiffEditorTabFilesManager {

  
  public static DiffEditorTabFilesManager getInstance(Project project) {
    return project.getInstance(DiffEditorTabFilesManager.class);
  }

  /**
   * Starts opening {@code diffFile} in an editor tab.
   *
   * @return the editors of the file, when they are opened
   */
  CompletableFuture<List<FileEditor>> showDiffFile(VirtualFile diffFile, boolean focusEditor);

  /**
   * Submits an open request of {@code diffFile} and does not wait for its editors. The tab and the focus come later.
   * The future completes with the editors. A cancel of the future before the tab opens stops the request.
   */
  default CompletableFuture<List<FileEditor>> requestShowDiffFile(VirtualFile diffFile, boolean requestFocus) {
    return showDiffFile(diffFile, requestFocus);
  }
}
