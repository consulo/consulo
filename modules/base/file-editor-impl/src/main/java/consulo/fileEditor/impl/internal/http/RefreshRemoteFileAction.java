/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.fileEditor.impl.internal.http;

import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.virtualFileSystem.http.HttpVirtualFile;
import consulo.virtualFileSystem.http.RemoteFileState;

/**
 * @author nik
 */
class RefreshRemoteFileAction extends DumbAwareAction implements AnActionWithSyncUpdate {
    private final HttpVirtualFile myFile;

    RefreshRemoteFileAction(HttpVirtualFile file) {
        super(FileEditorLocalize.remoteFileReloadActionText(), LocalizeValue.empty(), PlatformIconGroup.actionsRefresh());
        myFile = file;
    }

    @Override
    public void update(AnActionEvent e) {
        RemoteFileState state = myFile.getFileInfo().getState();
        e.getPresentation().setEnabled(state == RemoteFileState.DOWNLOADED || state == RemoteFileState.ERROR_OCCURRED);
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        myFile.refresh(true, false);
    }
}
