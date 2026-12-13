/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.versionControlSystem.change;

import consulo.application.ApplicationManager;
import consulo.application.SaveAndSyncHandler;
import consulo.document.FileDocumentManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.StoreReloadManager;
import consulo.versionControlSystem.internal.ChangeListManagerEx;

/**
 * Executes an action surrounding it with freezing-unfreezing of the ChangeListManager
 * and blocking/unblocking save/sync on frame de/activation.
 */
public class VcsFreezingProcess {

  private static final Logger LOG = Logger.getInstance(VcsFreezingProcess.class);

  
  private final String myReason;
  
  private final Runnable myRunnable;

  
  private final ChangeListManagerEx myChangeListManager;
  
  private final SaveAndSyncHandler mySaveAndSyncHandler;
  
  private final StoreReloadManager myStoreReloadManager;

  private final Project myProject;

  public VcsFreezingProcess(Project project, String operationTitle, Runnable runnable) {
    myProject = project;
    myReason = operationTitle;
    myRunnable = runnable;

    myStoreReloadManager = StoreReloadManager.getInstance(project);
    myChangeListManager = (ChangeListManagerEx)ChangeListManager.getInstance(project);
    mySaveAndSyncHandler = SaveAndSyncHandler.getInstance();
  }

  public void execute() {
    LOG.debug("starting");
    try {
      LOG.debug("saving documents, blocking project autosync");
      saveAndBlockInAwt();
      LOG.debug("freezing the ChangeListManager");
      freeze();
      try {
        LOG.debug("running the operation");
        myRunnable.run();
        LOG.debug("operation completed.");
      }
      finally {
        LOG.debug("unfreezing the ChangeListManager");
        unfreeze();
      }
    }
    finally {
      LOG.debug("unblocking project autosync");
      unblockInAwt();
    }
    LOG.debug("finished.");
  }

  private void saveAndBlockInAwt() {
    ApplicationManager.getApplication().invokeAndWait(() -> {
      myStoreReloadManager.blockReloadingProjectOnExternalChanges();
      FileDocumentManager.getInstance().saveAllDocuments();
      mySaveAndSyncHandler.blockSaveOnFrameDeactivation();
      mySaveAndSyncHandler.blockSyncOnFrameActivation();
      myProject.getMessageBus().syncPublisher(VcsFreezingProcessListener.class).onFreeze();
    });
  }

  private void unblockInAwt() {
    ApplicationManager.getApplication().invokeAndWait(() -> {
      myProject.getMessageBus().syncPublisher(VcsFreezingProcessListener.class).onUnfreeze();
      myStoreReloadManager.unblockReloadingProjectOnExternalChanges();
      mySaveAndSyncHandler.unblockSaveOnFrameDeactivation();
      mySaveAndSyncHandler.unblockSyncOnFrameActivation();
    });
  }

  private void freeze() {
    myChangeListManager.freeze(myReason);
  }

  private void unfreeze() {
    myChangeListManager.letGo();
  }
}
