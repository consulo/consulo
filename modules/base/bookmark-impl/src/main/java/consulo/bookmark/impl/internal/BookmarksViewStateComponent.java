// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.bookmark.impl.internal.state.BookmarksViewState;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.project.Project;
import jakarta.inject.Singleton;

@Singleton
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
@State(name = "BookmarksViewState", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public class BookmarksViewStateComponent implements PersistentStateComponent<BookmarksViewState> {
    private BookmarksViewState myState = new BookmarksViewState();

    public static BookmarksViewState getState(Project project) {
        return project.getInstance(BookmarksViewStateComponent.class).getState();
    }

    @Override
    public BookmarksViewState getState() {
        return myState;
    }

    @Override
    public void loadState(BookmarksViewState state) {
        myState = state;
    }
}
