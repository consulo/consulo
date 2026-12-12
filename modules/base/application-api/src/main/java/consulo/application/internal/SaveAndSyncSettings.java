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
package consulo.application.internal;

import consulo.application.SaveAndSyncHandler;

/**
 * What the user has chosen about saving the documents and syncing the files with the disk, as {@link SaveAndSyncHandler}
 * needs it.
 *
 * @author VISTALL
 * @since 2026-12-12
 */
public interface SaveAndSyncSettings {
    /**
     * {@code true} - the files are synced with the disk when the window of the IDE gets the focus
     */
    boolean isSyncOnFrameActivation();

    /**
     * {@code true} - everything is saved when the window of the IDE loses the focus
     */
    boolean isSaveOnFrameDeactivation();

    /**
     * {@code true} - the local roots are refreshed from time to time while nobody works with the IDE
     */
    boolean isBackgroundSync();

    /**
     * {@code true} - the documents are saved when the user has been inactive for a while
     */
    boolean isAutoSaveIfInactive();
}
