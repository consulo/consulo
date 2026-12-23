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
package consulo.ide.util;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.content.ContentFoldersSupportUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.util.ModuleUtilCore;
import consulo.module.Module;
import consulo.module.content.layer.ContentFolder;
import consulo.platform.Platform;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;
import consulo.util.io.FileUtil;
import consulo.util.lang.Comparing;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFilePathWrapper;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * A directory offered by a destination directory chooser: the directory, the path still to be created under it, and the
 * fragments its path is drawn with - the parts it shares with the other offered directories and the part that tells it apart.
 * <p>
 * An item without a directory stands for "no particular directory", such as "leave in the same source root".
 */
public final class DirectoryChooserItem {
    /**
     * A piece of the presentable path of an item. A common fragment is shared with every other item of the chooser.
     */
    public record PathFragment(String text, boolean common) {
    }

    private final @Nullable PsiDirectory myDirectory;
    private final @Nullable String myPostfix;
    private PathFragment[] myFragments = new PathFragment[0];
    private @Nullable String myRelativeToProjectPath;

    public DirectoryChooserItem(@Nullable PsiDirectory directory, @Nullable String postfix) {
        myDirectory = directory;
        myPostfix = postfix != null && !postfix.isEmpty() ? postfix : null;
    }

    public @Nullable PsiDirectory getDirectory() {
        return myDirectory;
    }

    /**
     * The relative path still to be created under the directory, or {@code null} when the directory itself is the target.
     */
    public @Nullable String getPostfix() {
        return myPostfix;
    }

    public PathFragment[] getFragments() {
        return myFragments;
    }

    public void setFragments(PathFragment[] fragments) {
        myFragments = fragments;
    }

    /**
     * Whether the path still to be created already exists under the directory.
     */
    @RequiredReadAction
    public boolean isExisting() {
        PsiDirectory directory = myDirectory;
        if (myPostfix == null || directory == null) {
            return true;
        }
        String relativePath = myPostfix.startsWith(File.separator) ? myPostfix.substring(File.separator.length()) : myPostfix;
        return directory.getVirtualFile().findFileByRelativePath(relativePath) != null;
    }

    @RequiredReadAction
    public Image getIcon() {
        PsiDirectory directory = myDirectory;
        if (directory != null) {
            VirtualFile virtualFile = directory.getVirtualFile();
            List<ContentFolder> contentFolders = ModuleUtilCore.getContentFolders(directory.getProject());
            for (ContentFolder contentFolder : contentFolders) {
                VirtualFile file = contentFolder.getFile();
                if (file == null) {
                    continue;
                }
                if (VirtualFileUtil.isAncestor(file, virtualFile, false)) {
                    return ContentFoldersSupportUtil.getContentFolderIcon(contentFolder.getType(), contentFolder.getProperties());
                }
            }
        }
        return PlatformIconGroup.nodesFolder();
    }

    public String getPresentableUrl() {
        String directoryUrl;
        PsiDirectory directory = myDirectory;
        if (directory != null) {
            directoryUrl = directory.getVirtualFile().getPresentableUrl();
            VirtualFile baseDir = directory.getProject().getBaseDir();
            if (baseDir != null) {
                String projectHomeUrl = baseDir.getPresentableUrl();
                if (directoryUrl.startsWith(projectHomeUrl)) {
                    directoryUrl = "..." + directoryUrl.substring(projectHomeUrl.length());
                }
            }
        }
        else {
            directoryUrl = "";
        }
        return myPostfix != null ? directoryUrl + myPostfix : directoryUrl;
    }

    /**
     * The path of the directory relative to the project, with its module in front.
     */
    public String getRelativeToProjectPath() {
        String relativePath = myRelativeToProjectPath;
        if (relativePath == null) {
            PsiDirectory directory = myDirectory;
            relativePath = directory != null ? calcRelativeToProjectPath(directory) : getPresentableUrl();
            myRelativeToProjectPath = relativePath;
        }
        return relativePath;
    }

    private static String calcRelativeToProjectPath(PsiDirectory directory) {
        VirtualFile file = directory.getVirtualFile();
        if (file instanceof VirtualFilePathWrapper pathWrapper) {
            return pathWrapper.getPresentablePath();
        }
        String url = file.getPresentableUrl();
        VirtualFile baseDir = directory.getProject().getBaseDir();
        if (baseDir != null) {
            String projectHomeUrl = baseDir.getPresentableUrl();
            if (url.startsWith(projectHomeUrl)) {
                url = "..." + url.substring(projectHomeUrl.length());
            }
        }
        Module module = ModuleUtilCore.findModuleForFile(file, directory.getProject());
        return module == null ? url : "[" + module.getName() + "] - " + url;
    }

    /**
     * Splits each of the presentable urls into the head all of them share, the part that tells it apart, and the tail all of
     * them share.
     *
     * @return the fragments of every url, in the order of the urls
     */
    public static List<PathFragment[]> buildFragments(List<String> presentableUrls) {
        List<String[]> paths = new ArrayList<>(presentableUrls.size());
        for (String url : presentableUrls) {
            paths.add(ArrayUtil.toStringArray(FileUtil.splitPath(url)));
        }
        FragmentBuilder headBuilder = new FragmentBuilder(paths) {
            @Override
            protected void append(String fragment, StringBuilder buffer) {
                buffer.append(mySeparator);
                buffer.append(fragment);
            }

            @Override
            protected int getFragmentIndex(String[] path, int index) {
                return path.length > index ? index : -1;
            }
        };
        String commonHead = headBuilder.execute();
        int headLimit = headBuilder.getIndex();
        FragmentBuilder tailBuilder = new FragmentBuilder(paths) {
            @Override
            protected void append(String fragment, StringBuilder buffer) {
                buffer.insert(0, fragment + mySeparator);
            }

            @Override
            protected int getFragmentIndex(String[] path, int index) {
                int result = path.length - 1 - index;
                return result > headLimit ? result : -1;
            }
        };
        String commonTail = tailBuilder.execute();
        int tailLimit = tailBuilder.getIndex();

        List<PathFragment[]> result = new ArrayList<>(paths.size());
        for (String[] path : paths) {
            String special = concat(path, headLimit, tailLimit);
            result.add(createFragments(commonHead, special, commonTail));
        }
        return result;
    }

    /**
     * Sets the fragments of every item from the presentable urls of all of them.
     */
    public static void buildFragmentsOf(List<DirectoryChooserItem> items) {
        List<String> urls = new ArrayList<>(items.size());
        for (DirectoryChooserItem item : items) {
            urls.add(item.getPresentableUrl());
        }
        List<PathFragment[]> fragments = buildFragments(urls);
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setFragments(fragments.get(i));
        }
    }

    private static @Nullable String concat(String[] strings, int headLimit, int tailLimit) {
        if (strings.length <= headLimit + tailLimit) {
            return null;
        }
        StringBuilder builder = new StringBuilder();
        String separator = "";
        for (int i = headLimit; i < strings.length - tailLimit; i++) {
            builder.append(separator);
            builder.append(strings[i]);
            separator = File.separator;
        }
        return builder.toString();
    }

    private static PathFragment[] createFragments(@Nullable String head, @Nullable String special, @Nullable String tail) {
        List<PathFragment> list = new ArrayList<>(3);
        if (head != null) {
            if (special != null || tail != null) {
                list.add(new PathFragment(head + File.separatorChar, true));
            }
            else {
                return new PathFragment[]{new PathFragment(head, true)};
            }
        }
        if (special != null) {
            if (tail != null) {
                list.add(new PathFragment(special + File.separatorChar, false));
            }
            else {
                list.add(new PathFragment(special, false));
            }
        }
        if (tail != null) {
            list.add(new PathFragment(tail, true));
        }
        return list.toArray(new PathFragment[list.size()]);
    }

    private static abstract class FragmentBuilder {
        private final List<String[]> myPaths;
        private final StringBuilder myBuffer = new StringBuilder();
        private int myIndex;
        protected String mySeparator = "";

        FragmentBuilder(List<String[]> paths) {
            myPaths = paths;
            myIndex = 0;
        }

        int getIndex() {
            return myIndex;
        }

        @Nullable String execute() {
            while (true) {
                String commonHead = getCommonFragment(myIndex);
                if (commonHead == null) {
                    break;
                }
                append(commonHead, myBuffer);
                mySeparator = File.separator;
                myIndex++;
            }
            return myIndex > 0 ? myBuffer.toString() : null;
        }

        protected abstract void append(String fragment, StringBuilder buffer);

        private @Nullable String getCommonFragment(int count) {
            String commonFragment = null;
            for (String[] path : myPaths) {
                int index = getFragmentIndex(path, count);
                if (index == -1) {
                    return null;
                }
                if (commonFragment == null) {
                    commonFragment = path[index];
                    continue;
                }
                if (!Comparing.strEqual(commonFragment, path[index], Platform.current().fs().isCaseSensitive())) {
                    return null;
                }
            }
            return commonFragment;
        }

        protected abstract int getFragmentIndex(String[] path, int index);
    }
}
