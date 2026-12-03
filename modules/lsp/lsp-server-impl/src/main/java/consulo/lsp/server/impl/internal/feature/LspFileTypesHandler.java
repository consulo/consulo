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
package consulo.lsp.server.impl.internal.feature;

import consulo.language.file.FileTypeManager;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.protocol.FileTypeInfo;
import consulo.lsp.server.impl.internal.protocol.IconInfo;
import consulo.lsp.server.impl.internal.protocol.IconsParams;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.fileType.FileNameMatcher;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.matcher.ExactFileNameMatcher;
import consulo.virtualFileSystem.fileType.matcher.ExtensionFileNameMatcher;
import consulo.virtualFileSystem.fileType.matcher.WildcardFileNameMatcher;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Lists the file types the server knows from its plugins, with the names they match and their icons, so the client
 * can show such files the way the server understands them. Icons that came to the client as keys are resolved here.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspFileTypesHandler {
    private final @Nullable LspImageExporter myImageExporter;

    public LspFileTypesHandler(@Nullable LspImageExporter imageExporter) {
        myImageExporter = imageExporter;
    }

    public CompletableFuture<List<FileTypeInfo>> handle() {
        FileTypeManager fileTypeManager = FileTypeManager.getInstance();

        List<FileTypeInfo> result = new ArrayList<>();
        for (FileType fileType : fileTypeManager.getRegisteredFileTypes()) {
            FileTypeInfo info = new FileTypeInfo();
            info.id = fileType.getId();
            info.name = fileType.getDisplayName().get();

            for (FileNameMatcher matcher : fileTypeManager.getAssociations(fileType)) {
                if (matcher instanceof ExtensionFileNameMatcher extensionMatcher) {
                    info.extensions.add("." + extensionMatcher.getExtension());
                }
                else if (matcher instanceof ExactFileNameMatcher exactMatcher) {
                    info.filenames.add(exactMatcher.getFileName());
                }
                else if (matcher instanceof WildcardFileNameMatcher wildcardMatcher) {
                    info.patterns.add(wildcardMatcher.getPattern());
                }
            }

            if (info.extensions.isEmpty() && info.filenames.isEmpty() && info.patterns.isEmpty()) {
                continue;
            }

            // the associations come in no particular order; the client keeps the file types it was told until they
            // change, so the same file types must always be told the same way
            Collections.sort(info.extensions);
            Collections.sort(info.filenames);
            Collections.sort(info.patterns);

            LspImageExporter imageExporter = myImageExporter;
            if (imageExporter != null) {
                Image icon = fileType.getIcon();
                info.iconLight = imageExporter.toSvg(icon, false);
                info.iconDark = imageExporter.toSvg(icon, true);
            }
            result.add(info);
        }

        result.sort(Comparator.comparing(info -> info.id));
        return CompletableFuture.completedFuture(result);
    }

    public CompletableFuture<List<String>> iconKeys() {
        LspImageExporter imageExporter = myImageExporter;
        return CompletableFuture.completedFuture(imageExporter == null ? List.of() : imageExporter.listKeys());
    }

    public CompletableFuture<List<IconInfo>> icons(IconsParams params) {
        List<IconInfo> result = new ArrayList<>();

        LspImageExporter imageExporter = myImageExporter;
        if (imageExporter != null) {
            for (String key : params.keys) {
                IconInfo info = new IconInfo();
                info.key = key;
                if (!params.pngOnly) {
                    info.light = imageExporter.toSvg(key, false);
                    info.dark = imageExporter.toSvg(key, true);
                }
                if (params.pngSize > 0) {
                    info.lightPng = imageExporter.toPng(key, false, params.pngSize);
                    info.darkPng = imageExporter.toPng(key, true, params.pngSize);
                }
                result.add(info);
            }
        }
        return CompletableFuture.completedFuture(result);
    }
}
