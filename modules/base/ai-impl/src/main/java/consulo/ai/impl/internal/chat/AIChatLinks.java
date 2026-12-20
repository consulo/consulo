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
package consulo.ai.impl.internal.chat;

import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.dumb.IndexNotReadyException;
import consulo.language.editor.QualifiedNameProviderUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.navigation.NavigationRunner;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Opens the links of the messages of a chat: code by its qualified name ({@code symbol:com.example.Name#method}),
 * files by their path - relative to the project, or {@code file:} - and anything else outside, in the browser.
 *
 * @author VISTALL
 * @since 2026-12-21
 */
final class AIChatLinks {
    static final String SYMBOL = "symbol:";

    /**
     * The line a path may end with - {@code #L12}, {@code #L12-L20} or {@code :12}.
     */
    private static final Pattern LINE = Pattern.compile("(?:#L(\\d+)(?:-L?\\d+)?|:(\\d+)(?::\\d+)?)$");

    /**
     * Inline code which is a qualified name - a package in lower case, then a class, maybe a member after {@code #}:
     * {@code com.example.Name}, {@code com.example.Name#method(int)}. Code already in a link is left alone.
     */
    private static final Pattern INLINE_SYMBOL = Pattern.compile(
        "(?<![\\[`])`((?:[a-z_][\\w$]*\\.)+[A-Z][\\w$]*(?:\\.[A-Z][\\w$]*)*(?:#[\\w$]+(?:\\([^)`]*\\))?)?)`(?![`\\]])"
    );

    private record Target(VirtualFile file, int offset) {
    }

    private final Project myProject;
    private final @Nullable Path myDirectory;
    private final Consumer<String> myMissing;

    /**
     * @param directory the directory relative paths start in - the project, null when it has none
     * @param missing   told the text to show when a link leads nowhere
     */
    AIChatLinks(Project project, @Nullable Path directory, Consumer<String> missing) {
        myProject = project;
        myDirectory = directory;
        myMissing = missing;
    }

    /**
     * Whether the markdown holds inline code {@link #linkInlineSymbols} makes a link of.
     */
    static boolean hasInlineSymbols(CharSequence markdown) {
        return INLINE_SYMBOL.matcher(markdown).find();
    }

    /**
     * Makes a link of inline code naming code by its qualified name - an agent writes them so without being asked to
     * link them. The parameters of a method stay in the text only.
     */
    static String linkInlineSymbols(String markdown) {
        Matcher matcher = INLINE_SYMBOL.matcher(markdown);
        if (!matcher.find()) {
            return markdown;
        }
        StringBuilder linked = new StringBuilder();
        do {
            String name = matcher.group(1);
            int parameters = name.indexOf('(');
            String target = parameters < 0 ? name : name.substring(0, parameters);
            matcher.appendReplacement(linked, Matcher.quoteReplacement("[`" + name + "`](" + SYMBOL + target + ")"));
        }
        while (matcher.find());
        matcher.appendTail(linked);
        return linked.toString();
    }

    @RequiredUIAccess
    void open(String href) {
        if (href.startsWith(SYMBOL)) {
            openSymbol(href.substring(SYMBOL.length()).strip());
        }
        else if (href.startsWith("file:")) {
            openPath(href, true);
        }
        else if (href.contains("://") || href.startsWith("mailto:")) {
            Platform.current().openInBrowser(href);
        }
        else {
            openPath(href, false);
        }
    }

    @RequiredUIAccess
    private void openSymbol(String qualifiedName) {
        CoroutineScope.launchAsync(
            myProject.coroutineContext(),
            () -> Coroutine
                .first(ReadLock.<Object, Optional<Target>>apply(ignored -> Optional.ofNullable(findSymbol(qualifiedName))))
                .then(UIAction.<Optional<Target>, Object>apply(target -> {
                    navigate(target.orElse(null), qualifiedName);
                    return target;
                }))
        );
    }

    @RequiredUIAccess
    private void openPath(String href, boolean uri) {
        Matcher line = LINE.matcher(href);
        boolean hasLine = line.find();
        String path = hasLine ? href.substring(0, line.start()) : href;
        int lineNumber = hasLine ? lineOf(line) : -1;
        CoroutineScope.launchAsync(
            myProject.coroutineContext(),
            () -> Coroutine
                .first(CodeExecution.<Object, Optional<VirtualFile>>apply(ignored -> Optional.ofNullable(findFile(path, uri))))
                .then(UIAction.<Optional<VirtualFile>, Object>apply(found -> {
                    VirtualFile file = found.orElse(null);
                    if (file == null) {
                        myMissing.accept(path);
                    }
                    else if (!myProject.isDisposed()) {
                        OpenFileDescriptorFactory.Builder builder = OpenFileDescriptorFactory.getInstance(myProject).newBuilder(file);
                        if (lineNumber > 0) {
                            builder.line(lineNumber - 1);
                        }
                        NavigationRunner.navigate(myProject, builder.build(), true);
                    }
                    return found;
                }))
        );
    }

    private static int lineOf(Matcher line) {
        String number = line.group(1) != null ? line.group(1) : line.group(2);
        try {
            return number == null ? -1 : Integer.parseInt(number);
        }
        catch (NumberFormatException e) {
            return -1;
        }
    }

    private @Nullable Target findSymbol(String qualifiedName) {
        if (myProject.isDisposed()) {
            return null;
        }
        PsiElement element;
        try {
            element = QualifiedNameProviderUtil.qualifiedNameToElement(qualifiedName, myProject);
        }
        catch (IndexNotReadyException e) {
            return null;
        }
        if (element == null) {
            return null;
        }
        PsiElement target = element.getNavigationElement();
        VirtualFile file = PsiUtilCore.getVirtualFile(target);
        return file == null ? null : new Target(file, Math.max(0, target.getTextOffset()));
    }

    @RequiredUIAccess
    private void navigate(@Nullable Target target, String qualifiedName) {
        if (target == null) {
            myMissing.accept(qualifiedName);
        }
        else if (!myProject.isDisposed()) {
            NavigationRunner.navigate(myProject, OpenFileDescriptorFactory.getInstance(myProject).newBuilder(target.file()).offset(target.offset()).build(), true);
        }
    }

    private @Nullable VirtualFile findFile(String path, boolean uri) {
        Path file;
        try {
            if (uri) {
                file = Path.of(URI.create(path));
            }
            else {
                Path written = Path.of(path);
                file = written.isAbsolute() || myDirectory == null ? written : myDirectory.resolve(written);
            }
        }
        catch (RuntimeException e) {
            return null;
        }
        // the agent may have written the file on its own, past the file system of the IDE
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file.normalize());
    }
}
