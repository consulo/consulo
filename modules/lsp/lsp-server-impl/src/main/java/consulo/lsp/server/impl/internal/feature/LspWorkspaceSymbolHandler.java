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

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.application.util.matcher.MinusculeMatcher;
import consulo.application.util.matcher.NameUtil;
import consulo.ide.navigation.ChooseByNameContributorEx;
import consulo.ide.navigation.GotoClassOrTypeContributor;
import consulo.ide.navigation.GotoSymbolContributor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.search.FindSymbolParameters;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.lsp.server.impl.internal.protocol.SymbolInformation;
import consulo.lsp.server.impl.internal.protocol.WorkspaceSymbolParams;
import consulo.navigation.ItemPresentation;
import consulo.navigation.NavigationItem;
import consulo.project.DumbService;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The symbols of the workspace: what Go to Class and Go to Symbol of Consulo find for the query, classes first, from
 * the sources of the project - the names its contributors know, matched like those popups do (prefix, camel humps).
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspWorkspaceSymbolHandler {
    private static final int MAX_NAMES = 100;
    private static final int MAX_SYMBOLS = 200;
    // SymbolKind.Class and SymbolKind.Variable of the protocol, when the icon of an item tells nothing
    private static final int CLASS_KIND = 5;
    private static final int SYMBOL_KIND = 13;

    private final Supplier<@Nullable Project> myProject;
    private final @Nullable LspImageExporter myImageExporter;

    public LspWorkspaceSymbolHandler(Supplier<@Nullable Project> project, @Nullable LspImageExporter imageExporter) {
        myProject = project;
        myImageExporter = imageExporter;
    }

    public CompletableFuture<List<SymbolInformation>> handle(WorkspaceSymbolParams params) {
        Project project = myProject.get();
        String query = params.query == null ? "" : params.query.trim();
        if (project == null || query.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            project,
            Coroutine.first(ReadLock.<Object, List<SymbolInformation>>apply(ignored -> find(project, query)))
        );
    }

    @RequiredReadAction
    private List<SymbolInformation> find(Project project, String query) {
        // the names come from the indexes, which are not there while the project is being indexed
        if (project.isDisposed() || DumbService.isDumb(project)) {
            return List.of();
        }

        MinusculeMatcher matcher = NameUtil.buildMatcher("*" + query).build();
        FindSymbolParameters parameters = FindSymbolParameters.simple(project, false);

        List<SymbolInformation> result = new ArrayList<>();
        Set<PsiElement> seen = new LinkedHashSet<>();
        collect(project.getApplication().getExtensionList(GotoClassOrTypeContributor.class), matcher, parameters, CLASS_KIND, seen, result);
        collect(project.getApplication().getExtensionList(GotoSymbolContributor.class), matcher, parameters, SYMBOL_KIND, seen, result);
        return result;
    }

    @RequiredReadAction
    private void collect(List<? extends ChooseByNameContributorEx> contributors,
                         MinusculeMatcher matcher,
                         FindSymbolParameters parameters,
                         int defaultKind,
                         Set<PsiElement> seen,
                         List<SymbolInformation> result) {
        for (ChooseByNameContributorEx contributor : contributors) {
            if (result.size() >= MAX_SYMBOLS) {
                return;
            }

            Set<String> names = new LinkedHashSet<>();
            contributor.processNames(name -> {
                if (matcher.matches(name)) {
                    names.add(name);
                }
                return true;
            }, parameters);

            List<String> best = new ArrayList<>(names);
            best.sort(Comparator.comparingInt((String name) -> -matcher.matchingDegree(name)).thenComparing(String::length));
            if (best.size() > MAX_NAMES) {
                best = best.subList(0, MAX_NAMES);
            }

            for (String name : best) {
                contributor.processElementsWithName(name, item -> {
                    SymbolInformation symbol = toSymbol(item, defaultKind, seen);
                    if (symbol != null) {
                        result.add(symbol);
                    }
                    return result.size() < MAX_SYMBOLS;
                }, parameters);
                if (result.size() >= MAX_SYMBOLS) {
                    return;
                }
            }
        }
    }

    @RequiredReadAction
    private @Nullable SymbolInformation toSymbol(NavigationItem item, int defaultKind, Set<PsiElement> seen) {
        if (!(item instanceof PsiElement element) || !element.isValid() || !seen.add(element)) {
            return null;
        }

        Location location = LspLocations.toLocation(element);
        if (location == null) {
            return null;
        }

        SymbolInformation symbol = new SymbolInformation();
        symbol.location = location;

        ItemPresentation presentation = item.getPresentation();
        String name = presentation == null ? null : presentation.getPresentableText().get();
        symbol.name = name == null || name.isEmpty() ? String.valueOf(item.getName()) : name;
        if (presentation != null) {
            String container = presentation.getLocationString();
            if (container != null && !container.isEmpty()) {
                symbol.containerName = container;
            }
        }

        Integer kind = null;
        LspImageExporter imageExporter = myImageExporter;
        Image icon = presentation == null ? null : presentation.getIcon();
        if (icon != null && imageExporter != null) {
            kind = LspIconKinds.toSymbolKind(imageExporter.toKey(icon));
        }
        symbol.kind = kind != null ? kind : defaultKind;
        return symbol;
    }
}
