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
package consulo.virtualFileSystem.util;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.WriteAction;
import consulo.application.progress.ProgressManager;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import consulo.util.io.*;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.RefreshQueue;
import consulo.virtualFileSystem.*;
import consulo.virtualFileSystem.archive.ArchiveFileSystem;
import consulo.virtualFileSystem.archive.ArchiveFileType;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import consulo.virtualFileSystem.internal.VfsImplUtil;
import consulo.virtualFileSystem.localize.VirtualFileSystemLocalize;
import org.jspecify.annotations.Nullable;

import java.io.*;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Extract part of consulo.ide.impl.idea.openapi.vfs.VfsUtilCore
 */
public final class VirtualFileUtil {
    private static final Logger LOG = Logger.getInstance(VirtualFileUtil.class);

    public static final char VFS_SEPARATOR_CHAR = '/';
    private static final String PROTOCOL_DELIMITER = ":";
    private static final String MAILTO = "mailto";

    public static String getReadableUrl(VirtualFile file) {
        String url = null;
        if (file.isInLocalFileSystem()) {
            url = file.getPresentableUrl();
        }
        if (url == null) {
            url = file.getUrl();
        }
        return url;
    }

    @Deprecated
    @DeprecationInfo("Use Path version")
    public static @Nullable VirtualFile getUserHomeDir() {
        Path path = Platform.current().user().homePath();
        return LocalFileSystem.getInstance().findFileByNioFile(path);
    }

    public static @Nullable URL getURL(String url) throws MalformedURLException {
        return URLUtil.isAbsoluteURL(url) ? convertToURL(url) : new URL("file", "", url);
    }

    /**
     * Searches for the file specified by given java,net.URL.
     * Note that this method currently tested only for "file" and "jar" protocols under Unix and Windows
     *
     * @param url the URL to find file by
     * @return <code>{@link VirtualFile}</code> if the file was found, <code>null</code> otherwise
     */
    public static @Nullable VirtualFile findFileByURL(URL url) {
        VirtualFileManager virtualFileManager = VirtualFileManager.getInstance();
        return findFileByURL(url, virtualFileManager);
    }

    public static @Nullable VirtualFile findFileByURL(URL url, VirtualFileManager virtualFileManager) {
        String vfUrl = convertFromUrl(url, virtualFileManager);
        return virtualFileManager.findFileByUrl(vfUrl);
    }

    public static String convertFromUrl(URL url, VirtualFileManager virtualFileManager) {
        String vfUrl = convertFromUrl(url);
        if (url.getProtocol().equals(URLUtil.JAR_PROTOCOL) && virtualFileManager.getFileSystem(StandardFileSystems.JAR_PROTOCOL) == null) {
            return StandardFileSystems.ZIP_PROTOCOL + vfUrl.substring(URLUtil.JAR_PROTOCOL.length());
        }
        return vfUrl;
    }

    public static String convertFromUrl(URL url) {
        String protocol = url.getProtocol();
        String path = url.getPath();
        if (protocol.equals(URLUtil.JAR_PROTOCOL)) {
            if (StringUtil.startsWithConcatenation(path, URLUtil.FILE_PROTOCOL, PROTOCOL_DELIMITER)) {
                try {
                    URL subURL = new URL(path);
                    path = subURL.getPath();
                }
                catch (MalformedURLException e) {
                    throw new RuntimeException(VirtualFileSystemLocalize.urlParseUnhandledException().get(), e);
                }
            }
            else {
                throw new RuntimeException(new IOException(VirtualFileSystemLocalize.urlParseError(url.toExternalForm()).get()));
            }
        }
        if (Platform.current().os().isWindows()) {
            while (!path.isEmpty() && path.charAt(0) == '/') {
                path = path.substring(1, path.length());
            }
        }

        path = URLUtil.unescapePercentSequences(path);
        return protocol + "://" + path;
    }

    /**
     * Converts VsfUrl info {@link URL}.
     *
     * @param vfsUrl VFS url (as constructed by {@link VirtualFile#getUrl()}
     * @return converted URL or null if error has occurred.
     */
    public static @Nullable URL convertToURL(String vfsUrl) {
        if (vfsUrl.startsWith("jar://") || vfsUrl.startsWith(StandardFileSystems.ZIP_PROTOCOL_PREFIX)) {
            try {
                // jar:// and zip:// have the same length
                return new URL("jar:file:///" + vfsUrl.substring(StandardFileSystems.ZIP_PROTOCOL_PREFIX.length()));
            }
            catch (MalformedURLException e) {
                return null;
            }
        }

        if (vfsUrl.startsWith(MAILTO)) {
            try {
                return new URL(vfsUrl);
            }
            catch (MalformedURLException e) {
                return null;
            }
        }

        String[] split = vfsUrl.split("://");

        if (split.length != 2) {
            LOG.debug("Malformed VFS URL: " + vfsUrl);
            return null;
        }

        String protocol = split[0];
        String path = split[1];

        try {
            if (protocol.equals(StandardFileSystems.FILE_PROTOCOL)) {
                return new URL(StandardFileSystems.FILE_PROTOCOL, "", path);
            }
            else {
                return URLUtil.internProtocol(new URL(vfsUrl));
            }
        }
        catch (MalformedURLException e) {
            LOG.debug("MalformedURLException occurred:" + e.getMessage());
            return null;
        }
    }

    /**
     * @return {@code true} if {@code file} is located under one of {@code roots} or equal to one of them
     */
    public static boolean isUnder(VirtualFile file, @Nullable Set<VirtualFile> roots) {
        if (roots == null || roots.isEmpty()) {
            return false;
        }

        VirtualFile parent = file;
        while (parent != null) {
            if (roots.contains(parent)) {
                return true;
            }
            parent = parent.getParent();
        }
        return false;
    }

    /**
     * @return {@code true} if {@code url} is located under one of {@code rootUrls} or equal to one of them
     */
    public static boolean isUnder(String url, @Nullable Collection<String> rootUrls) {
        if (rootUrls == null || rootUrls.isEmpty()) {
            return false;
        }

        for (String excludesUrl : rootUrls) {
            if (isEqualOrAncestor(excludesUrl, url)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isEqualOrAncestor(String ancestorUrl, String fileUrl) {
        if (ancestorUrl.equals(fileUrl)) {
            return true;
        }
        if (StringUtil.endsWithChar(ancestorUrl, '/')) {
            return fileUrl.startsWith(ancestorUrl);
        }
        else {
            return StringUtil.startsWithConcatenation(fileUrl, ancestorUrl, "/");
        }
    }

    /**
     * @param urlOrPath Url for virtual file
     * @return file name
     */
    public static @Nullable String extractFileName(@Nullable String urlOrPath) {
        if (urlOrPath == null) {
            return null;
        }
        int index = urlOrPath.lastIndexOf(VirtualFileUtil.VFS_SEPARATOR_CHAR);
        return index < 0 ? null : urlOrPath.substring(index + 1);
    }

    public static String urlToPath(@Nullable String url) {
        if (url == null) {
            return "";
        }
        return VirtualFileManager.extractPath(url);
    }

    @RequiredWriteAction
    public static void saveText(VirtualFile file, String text) throws IOException {
        Charset charset = file.getCharset();
        file.setBinaryContent(text.getBytes(charset));
    }

    /**
     * @return correct URL, must be used only for external communication
     */
    public static URI toUri(VirtualFile file) {
        String path = file.getPath();
        try {
            String protocol = file.getFileSystem().getProtocol();
            if (file.isInLocalFileSystem()) {
                if (Platform.current().os().isWindows() && path.charAt(0) != '/') {
                    path = '/' + path;
                }
                return new URI(protocol, "", path, null, null);
            }
            if (URLUtil.HTTP_PROTOCOL.equals(protocol)) {
                return new URI(URLUtil.HTTP_PROTOCOL + URLUtil.SCHEME_SEPARATOR + path);
            }
            return new URI(protocol, path, null);
        }
        catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /**
     * @return correct URL, must be used only for external communication
     */
    public static URI toUri(File file) {
        String path = file.toURI().getPath();
        try {
            if (Platform.current().os().isWindows() && path.charAt(0) != '/') {
                path = '/' + path;
            }
            return new URI(StandardFileSystems.FILE_PROTOCOL, "", path, null, null);
        }
        catch (URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    /**
     * uri - may be incorrect (escaping or missed "/" before disk name under windows), may be not fully encoded,
     * may contains query and fragment
     *
     * @return correct URI, must be used only for external communication
     */
    public static @Nullable URI toUri(String uri) {
        int index = uri.indexOf("://");
        if (index < 0) {
            // true URI, like mailto:
            try {
                return new URI(uri);
            }
            catch (URISyntaxException e) {
                LOG.debug(e);
                return null;
            }
        }

        if (Platform.current().os().isWindows() && uri.startsWith(LocalFileSystem.PROTOCOL_PREFIX)) {
            int firstSlashIndex = index + "://".length();
            if (uri.charAt(firstSlashIndex) != '/') {
                uri = LocalFileSystem.PROTOCOL_PREFIX + '/' + uri.substring(firstSlashIndex);
            }
        }

        try {
            return new URI(uri);
        }
        catch (URISyntaxException e) {
            LOG.debug("uri is not fully encoded", e);
            // so, uri is not fully encoded (space)
            try {
                int fragmentIndex = uri.lastIndexOf('#');
                String path = uri.substring(index + 1, fragmentIndex > 0 ? fragmentIndex : uri.length());
                String fragment = fragmentIndex > 0 ? uri.substring(fragmentIndex + 1) : null;
                return new URI(uri.substring(0, index), path, fragment);
            }
            catch (URISyntaxException e1) {
                LOG.debug(e1);
                return null;
            }
        }
    }

    public static @Nullable VirtualFile findFileByIoFile(File file, boolean refreshIfNeeded) {
        LocalFileSystem fileSystem = LocalFileSystem.getInstance();
        VirtualFile virtualFile = fileSystem.findFileByIoFile(file);
        if (refreshIfNeeded && (virtualFile == null || !virtualFile.isValid())) {
            virtualFile = fileSystem.refreshAndFindFileByIoFile(file);
        }
        return virtualFile;
    }

    @RequiredUIAccess
    public static @Nullable VirtualFile createDirectories(String directoryPath) throws IOException {
        return WriteAction.compute(() -> createDirectoryIfMissing(directoryPath));
    }

    @RequiredWriteAction
    public static VirtualFile createDirectoryIfMissing(VirtualFile parent, String relativePath) throws IOException {
        for (String each : StringUtil.split(relativePath, "/")) {
            VirtualFile child = parent.findChild(each);
            if (child == null) {
                child = parent.createChildDirectory(LocalFileSystem.getInstance(), each);
            }
            parent = child;
        }
        return parent;
    }

    @RequiredWriteAction
    public static @Nullable VirtualFile createDirectoryIfMissing(String directoryPath) throws IOException {
        String path = FileUtil.toSystemIndependentName(directoryPath);
        VirtualFile file = LocalFileSystem.getInstance().refreshAndFindFileByPath(path);
        if (file == null) {
            int pos = path.lastIndexOf('/');
            if (pos < 0) {
                return null;
            }
            VirtualFile parent = createDirectoryIfMissing(path.substring(0, pos));
            if (parent == null) {
                return null;
            }
            String dirName = path.substring(pos + 1);
            VirtualFile child = parent.findChild(dirName);
            if (child != null && child.isDirectory()) {
                return child;
            }
            return parent.createChildDirectory(LocalFileSystem.getInstance(), dirName);
        }
        return file;
    }

    @RequiredWriteAction
    public static VirtualFile createChildSequent(Object requestor, VirtualFile dir, String prefix, String extension) throws IOException {
        String dotExt = PathUtil.makeFileName("", extension);
        String fileName = prefix + dotExt;
        int i = 1;
        while (dir.findChild(fileName) != null) {
            fileName = prefix + "_" + i + dotExt;
            i++;
        }
        return dir.createChildData(requestor, fileName);
    }

    public static @Nullable VirtualFile findRelativeFile(@Nullable VirtualFile base, String... path) {
        VirtualFile file = base;

        for (String pathElement : path) {
            if (file == null) {
                return null;
            }
            if ("..".equals(pathElement)) {
                file = file.getParent();
            }
            else {
                file = file.findChild(pathElement);
            }
        }

        return file;
    }

    public static String fixIDEAUrl(String ideaUrl) {
        String ideaProtocolMarker = "://";
        int idx = ideaUrl.indexOf(ideaProtocolMarker);
        if (idx >= 0) {
            String s = ideaUrl.substring(0, idx);

            if (s.equals("jar") || s.equals(StandardFileSystems.ZIP_PROTOCOL)) {
                s = "jar:file";
            }
            String urlWithoutProtocol = ideaUrl.substring(idx + ideaProtocolMarker.length());
            ideaUrl = s + ":" + (urlWithoutProtocol.startsWith("/") ? "" : "/") + urlWithoutProtocol;
        }

        return ideaUrl;
    }

    public static String toIdeaUrl(String url) {
        return toIdeaUrl(url, true);
    }

    public static String toIdeaUrl(String url, boolean removeLocalhostPrefix) {
        return URLUtil.toIdeaUrl(url, removeLocalhostPrefix);
    }

    public static String fixURLforIDEA(String url) {
        // removeLocalhostPrefix - false due to backward compatibility reasons
        return toIdeaUrl(url, false);
    }

    public static @Nullable VirtualFile findRelativeFile(String uri, @Nullable VirtualFile base) {
        if (base != null) {
            if (!base.isValid()) {
                LOG.error("Invalid file name: " + base.getName() + ", url: " + uri);
            }
        }

        uri = uri.replace('\\', '/');

        if (uri.startsWith("file:///")) {
            uri = uri.substring("file:///".length());
            if (!Platform.current().os().isWindows()) {
                uri = "/" + uri;
            }
        }
        else if (uri.startsWith("file:/")) {
            uri = uri.substring("file:/".length());
            if (!Platform.current().os().isWindows()) {
                uri = "/" + uri;
            }
        }
        else {
            uri = StringUtil.trimStart(uri, "file:");
        }

        VirtualFile file = null;

        if (uri.startsWith("jar:file:/")) {
            uri = uri.substring("jar:file:/".length());
            if (!Platform.current().os().isWindows()) {
                uri = "/" + uri;
            }
            file = VirtualFileManager.getInstance().findFileByUrl(StandardFileSystems.ZIP_PROTOCOL_PREFIX + uri);
        }
        else if (!Platform.current().os().isWindows() && StringUtil.startsWithChar(uri, '/') || Platform.current().os().isWindows() && uri.length() >= 2 && Character.isLetter(uri.charAt(0)) && uri.charAt(1) == ':') {
            file = StandardFileSystems.local().findFileByPath(uri);
        }

        if (file == null && uri.contains(URLUtil.ARCHIVE_SEPARATOR)) {
            file = StandardFileSystems.zip().findFileByPath(uri);
            if (file == null && base == null) {
                file = VirtualFileManager.getInstance().findFileByUrl(uri);
            }
        }

        if (file == null) {
            if (base == null) {
                return StandardFileSystems.local().findFileByPath(uri);
            }
            if (!base.isDirectory()) {
                base = base.getParent();
            }
            if (base == null) {
                return StandardFileSystems.local().findFileByPath(uri);
            }
            file = VirtualFileManager.getInstance().findFileByUrl(base.getUrl() + "/" + uri);
            if (file == null) {
                return null;
            }
        }

        return file;
    }

    /**
     * Gets relative path of <code>file</code> to <code>root</code> when it's possible
     * This method is designed to be used for file descriptions (in trees, lists etc.)
     *
     * @param file the file
     * @param root candidate to be parent file (Project base dir, any content roots etc.)
     * @return relative path of {@code file} or full path if {@code root} is not actual ancestor of {@code file}
     */
    public static @Nullable String getRelativeLocation(@Nullable VirtualFile file, VirtualFile root) {
        if (file == null) {
            return null;
        }
        String path = getRelativePath(file, root);
        return path != null ? path : file.getPresentableUrl();
    }

    /**
     * Returns the relative path from one virtual file to another.
     *
     * @param src           the file from which the relative path is built.
     * @param dst           the file to which the path is built.
     * @param separatorChar the separator for the path components.
     * @return the relative path, or null if the files have no common ancestor.
     * @since 5.0.2
     */
    public static @Nullable String getPath(VirtualFile src, VirtualFile dst, char separatorChar) {
        VirtualFile commonAncestor = getCommonAncestor(src, dst);
        if (commonAncestor != null) {
            StringBuilder buffer = new StringBuilder();
            if (!Comparing.equal(src, commonAncestor)) {
                while (!Comparing.equal(src.getParent(), commonAncestor)) {
                    buffer.append("..").append(separatorChar);
                    src = Objects.requireNonNull(src.getParent());
                }
            }
            buffer.append(getRelativePath(dst, commonAncestor, separatorChar));
            return buffer.toString();
        }

        return null;
    }

    public static @Nullable String getRelativePath(VirtualFile file, VirtualFile ancestor) {
        return getRelativePath(file, ancestor, VFS_SEPARATOR_CHAR);
    }

    /**
     * Gets the relative path of <code>file</code> to its <code>ancestor</code>. Uses <code>separator</code> for
     * separating files.
     *
     * @param file      the file
     * @param ancestor  parent file
     * @param separator character to use as files separator
     * @return the relative path or {@code null} if {@code ancestor} is not ancestor for {@code file}
     */
    public static @Nullable String getRelativePath(VirtualFile file, VirtualFile ancestor, char separator) {
        if (!file.getFileSystem().equals(ancestor.getFileSystem())) {
            return null;
        }

        int length = 0;
        VirtualFile parent = file;
        while (true) {
            if (parent == null) {
                return null;
            }
            if (parent.equals(ancestor)) {
                break;
            }
            if (length > 0) {
                length++;
            }
            length += parent.getNameSequence().length();
            parent = parent.getParent();
        }

        char[] chars = new char[length];
        int index = chars.length;
        parent = file;
        while (true) {
            if (parent == null || parent.equals(ancestor)) {
                break;
            }
            if (index < length) {
                chars[--index] = separator;
            }
            CharSequence name = parent.getNameSequence();
            for (int i = name.length() - 1; i >= 0; i--) {
                chars[--index] = name.charAt(i);
            }
            parent = parent.getParent();
        }
        return new String(chars);
    }

    /**
     * Returns {@code true} if given virtual file represents broken symbolic link (which points to non-existent file).
     */
    public static boolean isBrokenLink(VirtualFile file) {
        return file.is(VFileProperty.SYMLINK) && file.getCanonicalPath() == null;
    }

    /**
     * Returns {@code true} if given virtual file represents broken or recursive symbolic link.
     */
    public static boolean isInvalidLink(VirtualFile link) {
        VirtualFile target = link.getCanonicalFile();
        return target == null || target.equals(link) || isAncestor(target, link, true);
    }

    /**
     * Makes a copy of the <code>file</code> in the <code>toDir</code> folder and returns it.
     *
     * @param requestor any object to control who called this method. Note that
     *                  it is considered to be an external change if <code>requestor</code> is <code>null</code>.
     *                  See {@link VirtualFileEvent#getRequestor}
     * @param file      file to make a copy of
     * @param toDir     directory to make a copy in
     * @return a copy of the file
     * @throws IOException if file failed to be copied
     */
    public static VirtualFile copyFile(Object requestor, VirtualFile file, VirtualFile toDir) throws IOException {
        return copyFile(requestor, file, toDir, file.getName());
    }

    /**
     * Makes a copy of the <code>file</code> in the <code>toDir</code> folder with the <code>newName</code> and returns it.
     *
     * @param requestor any object to control who called this method. Note that
     *                  it is considered to be an external change if <code>requestor</code> is <code>null</code>.
     *                  See {@link VirtualFileEvent#getRequestor}
     * @param file      file to make a copy of
     * @param toDir     directory to make a copy in
     * @param newName   new name of the file
     * @return a copy of the file
     * @throws IOException if file failed to be copied
     */
    @RequiredWriteAction
    public static VirtualFile copyFile(Object requestor, VirtualFile file, VirtualFile toDir, String newName) throws IOException {
        VirtualFile newChild = toDir.createChildData(requestor, newName);
        newChild.setBinaryContent(file.contentsToByteArray());
        return newChild;
    }

    public static VirtualFile[] toVirtualFileArray(Collection<? extends VirtualFile> files) {
        int size = files.size();
        if (size == 0) {
            return VirtualFile.EMPTY_ARRAY;
        }
        //noinspection SSBasedInspection
        return files.toArray(new VirtualFile[size]);
    }

    public static String pathToUrl(String path) {
        return VirtualFileManager.constructUrl(URLUtil.FILE_PROTOCOL, path);
    }

    public static boolean iterateChildrenRecursively(VirtualFile root,
                                                     @Nullable VirtualFileFilter filter,
                                                     Predicate<VirtualFile> iterator) {
        return iterateChildrenRecursively(root, filter, iterator, VirtualFileVisitor.EMPTY_OPTIONS);
    }

    public static boolean iterateChildrenRecursively(VirtualFile root,
                                                     @Nullable VirtualFileFilter filter,
                                                     Predicate<VirtualFile> iterator,
                                                     VirtualFileVisitor.Option... options) {
        VirtualFileVisitor.Result result = visitChildrenRecursively(root, new VirtualFileVisitor(options) {
            
            @Override
            public Result visitFileEx(VirtualFile file) {
                if (filter != null && !filter.accept(file)) {
                    return SKIP_CHILDREN;
                }
                if (!iterator.test(file)) {
                    return skipTo(root);
                }
                return CONTINUE;
            }
        });
        return !Comparing.equal(result.skipToParent, root);
    }

    @SuppressWarnings({"UnsafeVfsRecursion", "Duplicates"})
    public static VirtualFileVisitor.Result visitChildrenRecursively(VirtualFile file, VirtualFileVisitor<?> visitor) throws VirtualFileVisitor.VisitorException {
        ProgressManager.checkCanceled();
        boolean pushed = false;
        try {
            boolean visited = visitor.allowVisitFile(file);
            if (visited) {
                VirtualFileVisitor.Result result = visitor.visitFileEx(file);
                if (result.skipChildren) {
                    return result;
                }
            }

            Iterable<VirtualFile> childrenIterable = null;
            VirtualFile[] children = null;

            try {
                if (file.isValid() && visitor.allowVisitChildren(file) && !visitor.depthLimitReached()) {
                    childrenIterable = visitor.getChildrenIterable(file);
                    if (childrenIterable == null) {
                        children = file.getChildren();
                    }
                }
            }
            catch (InvalidVirtualFileAccessException e) {
                LOG.info("Ignoring: " + e.getMessage());
                return VirtualFileVisitor.CONTINUE;
            }

            if (childrenIterable != null) {
                visitor.saveValue();
                pushed = true;
                for (VirtualFile child : childrenIterable) {
                    VirtualFileVisitor.Result result = visitChildrenRecursively(child, visitor);
                    if (result.skipToParent != null && !Comparing.equal(result.skipToParent, child)) {
                        return result;
                    }
                }
            }
            else if (children != null && children.length != 0) {
                visitor.saveValue();
                pushed = true;
                for (VirtualFile child : children) {
                    VirtualFileVisitor.Result result = visitChildrenRecursively(child, visitor);
                    if (result.skipToParent != null && !Comparing.equal(result.skipToParent, child)) {
                        return result;
                    }
                }
            }

            if (visited) {
                visitor.afterChildrenVisited(file);
            }

            return VirtualFileVisitor.CONTINUE;
        }
        finally {
            visitor.restoreValue(pushed);
        }
    }

    public static <E extends Exception> VirtualFileVisitor.Result visitChildrenRecursively(VirtualFile file, VirtualFileVisitor visitor, Class<E> eClass) throws E {
        try {
            return visitChildrenRecursively(file, visitor);
        }
        catch (VirtualFileVisitor.VisitorException e) {
            Throwable cause = e.getCause();
            if (eClass.isInstance(cause)) {
                throw eClass.cast(cause);
            }
            throw e;
        }
    }

    public static InputStream byteStreamSkippingBOM(byte[] buf, VirtualFile file) throws IOException {
        @SuppressWarnings("IOResourceOpenedButNotSafelyClosed") BufferExposingByteArrayInputStream stream = new BufferExposingByteArrayInputStream(buf);
        return inputStreamSkippingBOM(stream, file);
    }

    /**
     * The byte order mark is skipped, but not lost: the file remembers it, unless it already knows one.
     */
    public static InputStream inputStreamSkippingBOM(InputStream stream, VirtualFile file) throws IOException {
        InputStream result = stream.markSupported() ? stream : new BufferedInputStream(stream);
        byte[] bom = CharsetToolkit.detectBOMFromStream(result);
        if (bom != null && file.getBOM() == null) {
            file.setBOM(bom);
        }
        return result;
    }

    public static OutputStream outputStreamAddingBOM(OutputStream stream, VirtualFile file) throws IOException {
        byte[] bom = file.getBOM();
        if (bom != null) {
            stream.write(bom);
        }
        return stream;
    }

    /**
     * Checks whether the <code>ancestor {@link VirtualFile}</code> is parent of <code>file
     * {@link VirtualFile}</code>.
     *
     * @param ancestor the file
     * @param file     the file
     * @param strict   if <code>false</code> then this method returns <code>true</code> if <code>ancestor</code>
     *                 and <code>file</code> are equal
     * @return <code>true</code> if <code>ancestor</code> is parent of <code>file</code>; <code>false</code> otherwise
     */
    public static boolean isAncestor(VirtualFile ancestor, VirtualFile file, boolean strict) {
        if (!file.getFileSystem().equals(ancestor.getFileSystem())) {
            return false;
        }
        VirtualFile parent = strict ? file.getParent() : file;
        while (true) {
            if (parent == null) {
                return false;
            }
            if (parent.equals(ancestor)) {
                return true;
            }
            parent = parent.getParent();
        }
    }

    public static void processFileRecursivelyWithoutIgnored(VirtualFile root, Predicate<VirtualFile> processor) {
        FileTypeRegistry ftm = FileTypeRegistry.getInstance();
        processFilesRecursively(root, processor, vf -> !ftm.isFileIgnored(vf));
    }

    public static boolean processFilesRecursively(VirtualFile root, Predicate<VirtualFile> processor) {
        if (!processor.test(root)) {
            return false;
        }

        if (root.isDirectory()) {
            Deque<List<VirtualFile>> queue = new ArrayDeque<>();

            queue.add(root.getRequiredChildren());

            do {
                for (VirtualFile file : queue.removeFirst()) {
                    if (!processor.test(file)) {
                        return false;
                    }
                    if (file.isDirectory()) {
                        queue.add(file.getRequiredChildren());
                    }
                }
            }
            while (!queue.isEmpty());
        }

        return true;
    }

    public static void processFilesRecursively(VirtualFile root, Predicate<VirtualFile> processor, Function<VirtualFile, Boolean> directoryFilter) {
        if (!processor.test(root)) {
            return;
        }

        if (root.isDirectory() && directoryFilter.apply(root)) {
            Deque<List<VirtualFile>> queue = new ArrayDeque<>();

            queue.add(root.getRequiredChildren());

            do {
                for (VirtualFile file : queue.removeFirst()) {
                    if (!processor.test(file)) {
                        return;
                    }
                    if (file.isDirectory() && directoryFilter.apply(file)) {
                        queue.add(file.getRequiredChildren());
                    }
                }
            }
            while (!queue.isEmpty());
        }
    }

    public static File virtualToIoFile(VirtualFile file) {
        return new File(VirtualFilePathUtil.toPresentableUrl(file.getUrl()));
    }

    public static List<File> virtualToIoFiles(Collection<VirtualFile> scope) {
        return ContainerUtil.map2List(scope, file -> virtualToIoFile(file));
    }

    public static List<VirtualFile> markDirty(boolean recursive, boolean reloadChildren, VirtualFile... files) {
        List<VirtualFile> list = ContainerUtil.filter(files, Objects::nonNull);
        if (list.isEmpty()) {
            return List.of();
        }

        for (VirtualFile file : list) {
            if (reloadChildren) {
                file.getChildren();
            }

            if (file instanceof NewVirtualFile) {
                if (recursive) {
                    ((NewVirtualFile) file).markDirtyRecursively();
                }
                else {
                    ((NewVirtualFile) file).markDirty();
                }
            }
        }
        return list;
    }

    /**
     * Refreshes the VFS information of the given files from the local file system.
     * <p>
     * This refresh is performed without help of the FileWatcher,
     * which means that all given files will be refreshed even if the FileWatcher didn't report any changes in them.
     * This method is slower, but more reliable, and should be preferred
     * when it is essential to make sure all the given VirtualFiles are actually refreshed from disk.
     * <p>
     * NB: when invoking synchronous refresh from a thread other than the event dispatch thread, the current thread must
     * NOT be in a read action.
     *
     * @see VirtualFile#refresh(boolean, boolean)
     */
    public static void markDirtyAndRefresh(boolean async, boolean recursive, boolean reloadChildren, VirtualFile... files) {
        List<VirtualFile> list = markDirty(recursive, reloadChildren, files);
        if (list.isEmpty()) {
            return;
        }
        RefreshQueue.getInstance().refresh(async, recursive, null, list);
    }

    public static String getUrlForLibraryRoot(File libraryRoot) {
        String path = FileUtil.toSystemIndependentName(libraryRoot.getAbsolutePath());
        FileType fileTypeByFileName = FileTypeRegistry.getInstance().getFileTypeByFileName(libraryRoot.getName());
        if (fileTypeByFileName instanceof ArchiveFileType) {

            String protocol = ((ArchiveFileType) fileTypeByFileName).getProtocol();

            return VirtualFileManager.constructUrl(protocol, path + ArchiveFileSystem.ARCHIVE_SEPARATOR);
        }
        else {
            return VirtualFileManager.constructUrl(LocalFileSystem.getInstance().getProtocol(), path);
        }
    }

    public static List<VirtualFile> getChildren(VirtualFile dir, VirtualFileFilter filter) {
        List<VirtualFile> result = null;
        for (VirtualFile child : dir.getRequiredChildren()) {
            if (filter.accept(child)) {
                if (result == null) {
                    result = new SmartList<>();
                }
                result.add(child);
            }
        }
        return result != null ? result : List.of();
    }

    /**
     * Gets the array of common ancestors for passed files.
     *
     * @param files array of files
     * @return array of common ancestors for passed files
     */
    public static VirtualFile[] getCommonAncestors(VirtualFile[] files) {
        // Separate files by first component in the path.
        HashMap<VirtualFile, Set<VirtualFile>> map = new HashMap<>();
        for (VirtualFile aFile : files) {
            VirtualFile directory = aFile.isDirectory() ? aFile : aFile.getParent();
            if (directory == null) {
                return VirtualFile.EMPTY_ARRAY;
            }
            VirtualFile[] path = getPathComponents(directory);
            Set<VirtualFile> filesSet;
            VirtualFile firstPart = path[0];
            if (map.containsKey(firstPart)) {
                filesSet = map.get(firstPart);
            }
            else {
                filesSet = new HashSet<>();
                map.put(firstPart, filesSet);
            }
            filesSet.add(directory);
        }
        // Find common ancestor for each set of files.
        List<VirtualFile> ancestorsList = new ArrayList<>();
        for (Set<VirtualFile> filesSet : map.values()) {
            VirtualFile ancestor = null;
            for (VirtualFile file : filesSet) {
                if (ancestor == null) {
                    ancestor = file;
                    continue;
                }
                ancestor = getCommonAncestor(ancestor, file);
                //assertTrue(ancestor != null);
            }
            ancestorsList.add(ancestor);
            filesSet.clear();
        }
        return toVirtualFileArray(ancestorsList);
    }

    /**
     * Gets the common ancestor for passed files, or {@code null} if the files do not have common ancestors.
     */
    public static @Nullable VirtualFile getCommonAncestor(Collection<? extends VirtualFile> files) {
        VirtualFile ancestor = null;
        for (VirtualFile file : files) {
            if (ancestor == null) {
                ancestor = file;
            }
            else {
                ancestor = getCommonAncestor(ancestor, file);
                if (ancestor == null) {
                    return null;
                }
            }
        }
        return ancestor;
    }

    /**
     * Gets the common ancestor for passed files, or null if the files do not have common ancestors.
     *
     * @param file1 fist file
     * @param file2 second file
     * @return common ancestor for the passed files. Returns <code>null</code> if
     * the files do not have common ancestor
     */
    public static @Nullable VirtualFile getCommonAncestor(VirtualFile file1, VirtualFile file2) {
        if (!file1.getFileSystem().equals(file2.getFileSystem())) {
            return null;
        }

        VirtualFile[] path1 = getPathComponents(file1);
        VirtualFile[] path2 = getPathComponents(file2);

        int lastEqualIdx = -1;
        for (int i = 0; i < path1.length && i < path2.length; i++) {
            if (path1[i].equals(path2[i])) {
                lastEqualIdx = i;
            }
            else {
                break;
            }
        }
        return lastEqualIdx == -1 ? null : path1[lastEqualIdx];
    }

    /**
     * Gets an array of files representing paths from root to the passed file.
     *
     * @param file the file
     * @return virtual files which represents paths from root to the passed file
     */
    static VirtualFile[] getPathComponents(VirtualFile file) {
        List<VirtualFile> componentsList = new ArrayList<>();
        while (file != null) {
            componentsList.add(file);
            file = file.getParent();
        }
        int size = componentsList.size();
        VirtualFile[] components = new VirtualFile[size];
        for (int i = 0; i < size; i++) {
            components[i] = componentsList.get(size - i - 1);
        }
        return components;
    }

    public static Url newFromVirtualFile(VirtualFile file) {
        if (file.isInLocalFileSystem()) {
            return Urls.newUri(file.getFileSystem().getProtocol(), file.getPath());
        }
        else {
            Url url = Urls.parseUrlUnsafe(file.getUrl());
            return url == null ? Urls.newPathUrl(file.getPath()) : url;
        }
    }

    public static String[] filterNames(String[] names) {
        int filteredCount = 0;
        for (String string : names) {
            if (isBadName(string)) {
                filteredCount++;
            }
        }
        if (filteredCount == 0) {
            return names;
        }

        String[] result = ArrayUtil.newStringArray(names.length - filteredCount);
        int count = 0;
        for (String string : names) {
            if (isBadName(string)) {
                continue;
            }
            result[count++] = string;
        }

        return result;
    }

    public static boolean isBadName(String name) {
        return name == null || name.isEmpty() || "/".equals(name) || "\\".equals(name);
    }

    public static VirtualFile getRootFile(VirtualFile file) {
        while (true) {
            VirtualFile parent = file.getParent();
            if (parent == null) {
                break;
            }
            file = parent;
        }
        return file;
    }

    public static @Nullable VirtualFile findContainingDirectory(VirtualFile file, CharSequence name) {
        VirtualFile parent = file.isDirectory() ? file : file.getParent();
        while (parent != null) {
            if (Comparing.equal(parent.getNameSequence(), name, Platform.current().fs().isCaseSensitive())) {
                return parent;
            }
            parent = parent.getParent();
        }
        return null;
    }

    public static String loadText(VirtualFile file) throws IOException {
        return loadText(file, (int) file.getLength());
    }

    public static String loadText(VirtualFile file, int length) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(file.getInputStream(), file.getCharset())) {
            return new String(FileUtil.loadText(reader, length));
        }
    }

    public static byte[] loadBytes(VirtualFile file) throws IOException {
        RawFileLoader rawFileLoader = RawFileLoader.getInstance();

        return rawFileLoader.isTooLarge(file.getLength())
            ? loadNBytes(file, rawFileLoader.getLargeFilePreviewSize())
            : file.contentsToByteArray();
    }

    /**
     * @return at most {@code maxLength} bytes from the start of the file, {@link VirtualFile#getBOM()} included
     */
    public static byte[] loadNBytes(VirtualFile file, int maxLength) throws IOException {
        try (InputStream stream = file.getInputStream()) {
            // the stream skips it, and without it the charset of the file can't be told
            byte[] bom = file.getBOM();
            if (bom == null) {
                return stream.readNBytes(maxLength);
            }
            return ArrayUtil.mergeArrays(bom, stream.readNBytes(Math.max(0, maxLength - bom.length)));
        }
    }

    /**
     * An experimental refresh-and-find routine that doesn't require a write-lock (and hence EDT).
     */
    public static void refreshAndFindFileByPath(
        NewVirtualFileSystem vfs,
        String path,
        Consumer<? super @Nullable NewVirtualFile> consumer
    ) {
        VfsImplUtil.refreshAndFindFileByPath(vfs, path, consumer);
    }
}
