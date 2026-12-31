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
package consulo.bookmark.impl.internal.action;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.bookmark.Bookmark;
import consulo.bookmark.BookmarksManager;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithAsyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.action.Presentation;
import consulo.ui.ex.action.coroutine.ActionSafeReadLock;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * An action for the bookmark of the selected place. What the place is needs the read lock, so it is found in the
 * background.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
abstract class ContextBookmarkAction extends DumbAwareAction implements AnActionWithAsyncUpdate {
    /**
     * @param bookmark  the bookmark of the selected place, null if several files are selected
     * @param bookmarks the bookmarks of the selected files if there are several ones, null otherwise
     */
    protected record Context(
        Project project,
        BookmarksManager manager,
        DataContext dataContext,
        @Nullable Bookmark bookmark,
        @Nullable List<Bookmark> bookmarks
    ) {
        /**
         * @return the bookmark of the selected place, null if there is none or several files are selected
         */
        @Nullable Bookmark single() {
            return bookmarks == null ? bookmark : null;
        }
    }

    protected ContextBookmarkAction(LocalizeValue text) {
        this(text, LocalizeValue.empty());
    }

    protected ContextBookmarkAction(LocalizeValue text, LocalizeValue description) {
        super(text, description);
        setEnabledInModalContext(true);
    }

    @RequiredReadAction
    private static @Nullable Context createContext(DataContext dataContext, String place) {
        Project project = dataContext.getData(Project.KEY);
        if (project == null || project.isDisposed()) {
            return null;
        }
        List<Bookmark> bookmarks = BookmarkActionUtil.getContextBookmarks(dataContext);
        Bookmark bookmark = bookmarks == null ? BookmarkActionUtil.getContextBookmark(dataContext, place) : null;
        return new Context(project, BookmarksManager.getInstance(project), dataContext, bookmark, bookmarks);
    }

    @Override
    public Coroutine<?, ?> updateAsync(AnActionEvent e) {
        return ActionSafeReadLock.run(
            e,
            p -> p.setEnabledAndVisible(e.hasData(Project.KEY)),
            p -> {
                Context context = createContext(e.getDataContext(), e.getPlace());
                if (context == null) {
                    p.setEnabledAndVisible(false);
                }
                else {
                    update(p, context, e);
                }
            }
        ).toCoroutine();
    }

    protected abstract void update(Presentation presentation, Context context, AnActionEvent event);

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        Project project = e.getRequiredData(Project.KEY);
        DataContext dataContext = DataManager.getInstance().createAsyncDataContext(e.getDataContext());
        String place = e.getPlace();
        ReadAction.nonBlocking(() -> createContext(dataContext, place))
            .expireWith(project)
            .submitDefault()
            .onSuccess(context -> {
                if (context != null) {
                    project.getUIAccess().give(() -> perform(context));
                }
            });
    }

    @RequiredUIAccess
    protected abstract void perform(Context context);
}
