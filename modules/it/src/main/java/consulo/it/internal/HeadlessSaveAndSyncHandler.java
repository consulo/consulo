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
package consulo.it.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.internal.SaveAndSyncSettings;
import consulo.application.progress.ProgressManager;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.impl.internal.BaseSaveAndSyncHandler;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

/**
 * The handler of an IDE with nothing to tell it that a frame got or lost the focus: a test calls
 * {@link #onFrameActivated()} and {@link #onFrameDeactivated()} itself. Saving and syncing are on, as they are by default.
 *
 * @author VISTALL
 * @since 2026-12-12
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.INTEGRATION_TEST)
public class HeadlessSaveAndSyncHandler extends BaseSaveAndSyncHandler {
    @Inject
    public HeadlessSaveAndSyncHandler(Application application, ProgressManager progressManager, FileDocumentManager fileDocumentManager) {
        super(application, new Settings(), progressManager, fileDocumentManager);
    }

    private static final class Settings implements SaveAndSyncSettings {
        @Override
        public boolean isSyncOnFrameActivation() {
            return true;
        }

        @Override
        public boolean isSaveOnFrameDeactivation() {
            return true;
        }

        @Override
        public boolean isBackgroundSync() {
            return false;
        }

        @Override
        public boolean isAutoSaveIfInactive() {
            return false;
        }
    }
}
