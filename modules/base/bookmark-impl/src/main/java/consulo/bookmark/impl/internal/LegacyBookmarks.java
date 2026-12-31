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
package consulo.bookmark.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

/**
 * The bookmarks as they were saved before they had groups. They are read once, and saved no more after that.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
@State(name = "BookmarkManagerImpl", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class LegacyBookmarks implements PersistentStateComponent<Element> {
    private volatile @Nullable Element myState;
    private volatile boolean myTaken;

    @Nullable Element take() {
        Element state = myState;
        myState = null;
        myTaken = true;
        return state;
    }

    @Override
    public @Nullable Element getState() {
        // an empty element removes what was saved before
        return myTaken ? new Element("state") : myState;
    }

    @Override
    public void loadState(Element state) {
        myState = state;
    }
}
