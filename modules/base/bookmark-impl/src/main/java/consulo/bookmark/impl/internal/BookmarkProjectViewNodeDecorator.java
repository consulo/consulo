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

import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.BookmarkType;
import consulo.bookmark.BookmarksManager;
import consulo.bookmark.FileBookmark;
import consulo.bookmark.impl.internal.provider.LineBookmarkProvider;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.language.icon.IconDescriptor;
import consulo.project.Project;
import consulo.project.ui.view.tree.ProjectViewNode;
import consulo.project.ui.view.tree.ProjectViewNodeDecorator;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;

/**
 * Shows the icon of the bookmark next to the icon of a file or a directory which has it.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtensionImpl
public class BookmarkProjectViewNodeDecorator implements ProjectViewNodeDecorator {
    private final Project myProject;

    @Inject
    public BookmarkProjectViewNodeDecorator(Project project) {
        myProject = project;
    }

    @Override
    public void decorate(ProjectViewNode node, PresentationData data) {
        VirtualFile file = node.getVirtualFile();
        Image icon = data.getIcon();
        LineBookmarkProvider provider = LineBookmarkProvider.find(myProject);
        if (file == null || icon == null || provider == null || node instanceof BookmarkNode<?>) {
            return;
        }
        FileBookmark bookmark = provider.createBookmark(file, -1);
        BookmarkType type = bookmark == null ? null : BookmarksManager.getInstance(myProject).getType(bookmark);
        if (type != null) {
            IconDescriptor descriptor = new IconDescriptor(icon);
            descriptor.setRightIcon(type.getIcon());
            data.setIcon(descriptor.toIcon());
        }
    }
}
