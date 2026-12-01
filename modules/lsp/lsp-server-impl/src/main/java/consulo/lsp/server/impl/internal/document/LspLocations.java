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
package consulo.lsp.server.impl.internal.document;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.VirtualFileManager;
import org.jspecify.annotations.Nullable;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Places in files, as the client is told of them. A file on disk is named by its {@code file:} URI. A file which is
 * not on disk as such - a class inside an archive of a library - is named by a URI of the scheme
 * {@link #SCHEME}, carrying the URL of the file in the virtual file system; the client asks for its text.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class LspLocations {
    public static final String SCHEME = "consulo-vfs";

    private static final String URL_PARAMETER = "url=";

    @RequiredReadAction
    public static @Nullable Location toLocation(@Nullable PsiFile file, TextRange range) {
        if (file == null) {
            return null;
        }

        VirtualFile virtualFile = file.getVirtualFile();
        if (virtualFile == null) {
            return null;
        }

        Document document = FileDocumentManager.getInstance().getDocument(virtualFile);
        if (document == null || range.getEndOffset() > document.getTextLength()) {
            return null;
        }

        Location location = new Location();
        location.uri = toUri(virtualFile);
        location.range.start = LspPositions.toPosition(document, range.getStartOffset());
        location.range.end = LspPositions.toPosition(document, range.getEndOffset());
        return location;
    }

    /**
     * @return where the element is declared: its name when it has one, else its start
     */
    @RequiredReadAction
    public static @Nullable Location toLocation(PsiElement element) {
        PsiElement navigation = element.getNavigationElement();
        if (!navigation.isValid()) {
            return null;
        }

        PsiElement identifier = navigation instanceof PsiNameIdentifierOwner owner ? owner.getNameIdentifier() : null;
        if (identifier != null && identifier.getContainingFile() == navigation.getContainingFile()) {
            return toLocation(navigation.getContainingFile(), identifier.getTextRange());
        }

        if (navigation instanceof PsiFile file) {
            return toLocation(file, TextRange.EMPTY_RANGE);
        }

        int offset = Math.max(0, navigation.getTextOffset());
        return toLocation(navigation.getContainingFile(), new TextRange(offset, offset));
    }

    public static String toUri(VirtualFile file) {
        if (file.isInLocalFileSystem()) {
            return Path.of(file.getPath()).toUri().toString();
        }
        return SCHEME + ":/" + URLEncoder.encode(file.getName(), StandardCharsets.UTF_8).replace("+", "%20")
            + "?" + URL_PARAMETER + URLEncoder.encode(file.getUrl(), StandardCharsets.UTF_8);
    }

    /**
     * @return the file a URI of the scheme {@link #SCHEME} names, null when it is not such a URI or the file is gone
     */
    public static @Nullable VirtualFile findFile(String uri) {
        if (!uri.startsWith(SCHEME + ":")) {
            return null;
        }

        int queryStart = uri.indexOf('?');
        if (queryStart < 0) {
            return null;
        }

        // a client may hand the URI back with more of it escaped than it was given, the separator included
        String query = URLDecoder.decode(uri.substring(queryStart + 1), StandardCharsets.UTF_8);
        if (!query.startsWith(URL_PARAMETER)) {
            return null;
        }
        return VirtualFileManager.getInstance().findFileByUrl(query.substring(URL_PARAMETER.length()));
    }

    private LspLocations() {
    }
}
