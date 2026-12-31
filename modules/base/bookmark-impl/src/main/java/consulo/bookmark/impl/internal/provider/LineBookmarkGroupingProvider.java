// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.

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
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.bookmark.BookmarkGroupingProvider;
import consulo.bookmark.impl.internal.BookmarksViewStateComponent;
import consulo.bookmark.impl.internal.ui.tree.BookmarkNode;
import consulo.bookmark.impl.internal.ui.tree.FileNode;
import consulo.bookmark.impl.internal.ui.tree.GroupNode;
import consulo.bookmark.impl.internal.ui.tree.LineNode;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shows the bookmarks of the lines of a file below the file.
 */
@ExtensionImpl(order = "last")
public class LineBookmarkGroupingProvider implements BookmarkGroupingProvider {
    private final Project myProject;

    @Inject
    public LineBookmarkGroupingProvider(Project project) {
        myProject = project;
    }

    @Override
    @RequiredReadAction
    public List<AbstractTreeNode<?>> prepareGroup(List<AbstractTreeNode<?>> nodes) {
        BookmarkNode<?> node = null;
        for (AbstractTreeNode<?> it : nodes) {
            if (it instanceof FileNode fileNode) {
                fileNode.ungroup(); // clean all file groups if needed
            }
            if (it instanceof LineNode lineNode && !(node instanceof LineNode)) {
                node = lineNode;
            }
            else if (it instanceof UrlNode urlNode && node == null) {
                node = urlNode;
            }
        }
        LineBookmarkProvider provider = LineBookmarkProvider.find(myProject);
        if (node == null
            || provider == null
            || node.getBookmarksView() == null
            || node.getBookmarksView().isPopup()
            || !BookmarksViewStateComponent.getState(myProject).groupLineBookmarks) {
            return nodes; // grouping disabled
        }

        Map<VirtualFile, FileNode> cache = node.getParent() instanceof GroupNode groupNode ? groupNode.getGroupingFileNodes() : new HashMap<>();
        Map<VirtualFile, @Nullable FileNode> map = new LinkedHashMap<>();
        for (AbstractTreeNode<?> it : nodes) {
            if (it instanceof FileNode fileNode) {
                map.put(fileNode.getVirtualFile(), fileNode);
            }
            else if (it instanceof LineNode || it instanceof UrlNode) {
                VirtualFile file = ((BookmarkNode<?>) it).getVirtualFile();
                if (file != null) {
                    map.putIfAbsent(file, null);
                }
            }
        }
        for (Map.Entry<VirtualFile, @Nullable FileNode> entry : map.entrySet()) {
            if (entry.getValue() == null) {
                VirtualFile file = entry.getKey();
                FileNode fileNode = cache.computeIfAbsent(file, it -> new FileNode(myProject, new FileBookmarkImpl(provider, it)));
                fileNode.ungroup();
                fileNode.setBookmarkGroup(node.getBookmarkGroup());
                fileNode.setParent(node.getParent());
                entry.setValue(fileNode);
            }
        }
        cache.keySet().retainAll(map.keySet());

        List<AbstractTreeNode<?>> result = new ArrayList<>();
        for (AbstractTreeNode<?> it : nodes) {
            AbstractTreeNode<?> grouped = it;
            if (it instanceof FileNode fileNode) {
                grouped = fileNode.grouped();
            }
            else if (it instanceof LineNode || it instanceof UrlNode) {
                FileNode fileNode = map.get(((BookmarkNode<?>) it).getVirtualFile());
                grouped = fileNode == null ? it : fileNode.grouped(it);
            }
            if (grouped != null) {
                result.add(grouped);
            }
        }
        return result;
    }
}
