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

import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginManager;
import consulo.language.file.FileTypeManager;
import consulo.language.file.LanguageFileType;
import consulo.language.plain.PlainTextLanguage;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.protocol.FileTypeInfo;
import consulo.lsp.server.impl.internal.protocol.IconInfo;
import consulo.lsp.server.impl.internal.protocol.IconsParams;
import consulo.ui.image.IconLibraryManager;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.fileType.FileNameMatcher;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.matcher.ExactFileNameMatcher;
import consulo.virtualFileSystem.fileType.matcher.ExtensionFileNameMatcher;
import consulo.virtualFileSystem.fileType.matcher.WildcardFileNameMatcher;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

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
            if (fileType instanceof LanguageFileType languageFileType && languageFileType.getLanguage() != PlainTextLanguage.INSTANCE) {
                info.language = languageFileType.getLanguage().getID();
            }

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

    /**
     * What the icons depend on - the icon library in use and the plugins that bring icons, down to the size of their
     * jars, which changes with a rebuild that keeps the version - so a client keeping copies of the icons knows when
     * they are out of date without asking for all of them.
     */
    public CompletableFuture<String> iconsFingerprint() {
        StringBuilder text = new StringBuilder(IconLibraryManager.get().getActiveLibraryId());
        List<PluginDescriptor> plugins = new ArrayList<>(PluginManager.getPlugins());
        plugins.sort(Comparator.comparing(plugin -> plugin.getPluginId().getIdString()));
        for (PluginDescriptor plugin : plugins) {
            if (!plugin.isLoaded()) {
                continue;
            }
            text.append('|').append(plugin.getPluginId().getIdString()).append(':').append(plugin.getVersion());
            text.append(':').append(jarsSize(plugin.getNioPath()));
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            return CompletableFuture.completedFuture(HexFormat.of().formatHex(digest));
        }
        catch (NoSuchAlgorithmException e) {
            return CompletableFuture.completedFuture(text.toString());
        }
    }

    private static long jarsSize(@Nullable Path pluginPath) {
        if (pluginPath == null || !Files.isDirectory(pluginPath)) {
            return 0;
        }
        try (Stream<Path> files = Files.walk(pluginPath)) {
            return files.filter(file -> file.getFileName().toString().endsWith(".jar")).mapToLong(file -> {
                try {
                    return Files.size(file);
                }
                catch (IOException e) {
                    return 0;
                }
            }).sum();
        }
        catch (IOException | UncheckedIOException e) {
            return 0;
        }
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
