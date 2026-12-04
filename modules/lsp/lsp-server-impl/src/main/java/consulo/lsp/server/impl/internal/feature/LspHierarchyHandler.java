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
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorKeys;
import consulo.content.scope.SearchScope;
import consulo.dataContext.DataContext;
import consulo.document.Document;
import consulo.language.Language;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.hierarchy.HierarchyKind;
import consulo.language.editor.hierarchy.HierarchyModel;
import consulo.language.editor.hierarchy.HierarchyNodeDescriptor;
import consulo.language.editor.hierarchy.HierarchyOption;
import consulo.language.editor.hierarchy.HierarchyProvider;
import consulo.language.editor.hierarchy.HierarchyRequest;
import consulo.language.editor.hierarchy.HierarchyScope;
import consulo.language.editor.hierarchy.HierarchyTreeStructure;
import consulo.language.editor.hierarchy.HierarchyViewType;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiNamedElement;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.localize.LocalizeValue;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspLocations;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.HierarchyCall;
import consulo.lsp.server.impl.internal.protocol.HierarchyItem;
import consulo.lsp.server.impl.internal.protocol.Location;
import consulo.lsp.server.protocol.TextDocumentPositionParams;
import consulo.navigation.ItemPresentation;
import consulo.navigation.NavigationItem;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.CompletableFuture;

/**
 * The hierarchies of Consulo - of types, of calls - a level at a time: the item at a position, then what is above or
 * below an item, as the view of a hierarchy builds it for the item as its base.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspHierarchyHandler {
    private static final String ITEM_ID = "consuloHierarchyItem";
    private static final int MAX_ITEMS = 5000;
    // SymbolKind.Class of the protocol, when the icon of an element tells nothing
    private static final int DEFAULT_KIND = 5;

    /**
     * Every scope - what the view of a hierarchy shows first.
     */
    private static final HierarchyScope ALL_SCOPE = new HierarchyScope() {
        @Override
        public String getId() {
            return "All";
        }

        @Override
        public LocalizeValue getPresentableName() {
            return LocalizeValue.of(getId());
        }

        @Override
        public boolean isInScope(PsiElement baseElement, PsiElement srcElement) {
            return true;
        }

        @Override
        public SearchScope getSearchScope(PsiElement element) {
            return GlobalSearchScope.allScope(element.getProject());
        }
    };

    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspImageExporter myImageExporter;
    private final AtomicLong myNextItemId = new AtomicLong();
    // the elements of the items given to the client, the oldest forgotten first
    private final Map<Long, SmartPsiElementPointer<PsiElement>> myItems = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, SmartPsiElementPointer<PsiElement>> eldest) {
            return size() > MAX_ITEMS;
        }
    };

    public LspHierarchyHandler(LspDocumentManager documentManager, @Nullable LspImageExporter imageExporter) {
        myDocumentManager = documentManager;
        myImageExporter = imageExporter;
    }

    /**
     * The item of the hierarchy at the position - the class the caret is in or refers to, say.
     */
    public CompletableFuture<List<HierarchyItem>> prepare(HierarchyKind kind, TextDocumentPositionParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
                    Editor editor = openDocument.getEditor();
                    if (editor == null || editor.isDisposed()) {
                        return Boolean.FALSE;
                    }
                    Document document = editor.getDocument();
                    PsiDocumentManager.getInstance(project).commitDocument(document);
                    editor.getCaretModel().moveToOffset(LspPositions.toOffset(document, params.position));
                    return Boolean.TRUE;
                }))
                .then(ReadLock.<Boolean, List<HierarchyItem>>apply(ready -> ready ? prepare(kind, openDocument) : List.of()))
        );
    }

    /**
     * The level above or below the item: its children in the view of the type.
     */
    public CompletableFuture<List<HierarchyItem>> children(HierarchyKind kind, HierarchyViewType viewType, HierarchyItem item) {
        SmartPsiElementPointer<PsiElement> pointer = findPointer(item);
        if (pointer == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            pointer.getProject(),
            Coroutine.first(ReadLock.<Object, List<HierarchyItem>>apply(ignored -> children(kind, viewType, pointer)))
        );
    }

    @RequiredReadAction
    private List<HierarchyItem> prepare(HierarchyKind kind, LspOpenDocument openDocument) {
        Editor editor = openDocument.getEditor();
        Project project = openDocument.getProject();
        PsiFile psiFile = editor == null ? null : PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        if (editor == null || psiFile == null) {
            return List.of();
        }

        // the element the caret refers to, else the one it is at, as the data of an editor names it
        int offset = editor.getCaretModel().getOffset();
        PsiElement element = TargetElementUtil.findTargetElement(editor, TargetElementUtil.getAllAccepted(), offset);
        if (element == null) {
            element = psiFile.findElementAt(offset);
        }

        DataContext dataContext = DataContext.builder()
            .add(Project.KEY, project)
            .add(Editor.KEY, editor)
            .add(EditorKeys.EDITOR_SNAPSHOT, editor)
            .add(PsiFile.KEY, psiFile)
            .add(PsiElement.KEY, element)
            .add(VirtualFile.KEY, openDocument.getFile())
            .build();

        for (HierarchyProvider<?> provider : providers(project, kind, psiFile.getLanguage())) {
            PsiElement target = provider.getTarget(dataContext);
            if (target != null && target.isValid()) {
                HierarchyItem item = toItem(target);
                return item == null ? List.of() : List.of(item);
            }
        }
        return List.of();
    }

    @RequiredReadAction
    private List<HierarchyItem> children(HierarchyKind kind, HierarchyViewType viewType, SmartPsiElementPointer<PsiElement> pointer) {
        PsiElement element = pointer.getElement();
        if (element == null || !element.isValid()) {
            return List.of();
        }

        List<HierarchyItem> result = new ArrayList<>();
        for (Node node : childNodes(kind, viewType, element)) {
            HierarchyItem item = toItem(node.element());
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * The calls to or from the item: its callers with where they call it ({@code incoming}), or what it calls with where
     * it calls them.
     */
    public CompletableFuture<List<HierarchyCall>> calls(HierarchyKind kind, HierarchyViewType viewType, HierarchyItem item, boolean incoming) {
        SmartPsiElementPointer<PsiElement> pointer = findPointer(item);
        if (pointer == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            pointer.getProject(),
            Coroutine.first(ReadLock.<Object, List<HierarchyCall>>apply(ignored -> calls(kind, viewType, pointer, incoming)))
        );
    }

    @RequiredReadAction
    private List<HierarchyCall> calls(
        HierarchyKind kind,
        HierarchyViewType viewType,
        SmartPsiElementPointer<PsiElement> pointer,
        boolean incoming
    ) {
        PsiElement element = pointer.getElement();
        if (element == null || !element.isValid()) {
            return List.of();
        }

        List<HierarchyCall> result = new ArrayList<>();
        for (Node node : childNodes(kind, viewType, element)) {
            HierarchyItem item = toItem(node.element());
            if (item == null) {
                continue;
            }
            HierarchyCall call = new HierarchyCall();
            if (incoming) {
                call.from = item;
            }
            else {
                call.to = item;
            }
            // the call site the node opens, in the file of the caller
            PsiElement site = node.site();
            Location location = site == null ? null : LspLocations.toLocation(site.getContainingFile(), site.getTextRange());
            if (location != null) {
                call.fromRanges.add(location.range);
            }
            result.add(call);
        }
        return result;
    }

    /**
     * A node of a hierarchy: the element it stands for, and the element opening it goes to - for a call, the call site.
     */
    private record Node(PsiElement element, @Nullable PsiElement site) {
    }

    /**
     * @return the nodes the view of the type has under the element as its base
     */
    @RequiredReadAction
    private static List<Node> childNodes(HierarchyKind kind, HierarchyViewType viewType, PsiElement element) {
        Project project = element.getProject();
        HierarchyTreeStructure structure = null;
        for (HierarchyProvider<?> provider : providers(project, kind, element.getLanguage())) {
            structure = createStructure(provider, project, element, viewType);
            if (structure != null) {
                break;
            }
        }
        if (structure == null) {
            return List.of();
        }

        List<Node> result = new ArrayList<>();
        for (Object child : structure.getChildElements(structure.getBaseDescriptor())) {
            if (!(child instanceof HierarchyNodeDescriptor descriptor)) {
                continue;
            }
            // what the hierarchy shows for the node - for a call, the method it is in rather than the call itself
            PsiElement childElement = descriptor.getHierarchyElement();
            if (childElement != null && childElement.isValid()) {
                PsiElement site = descriptor.getOpenFileElement();
                result.add(new Node(childElement, site != null && site.isValid() ? site : null));
            }
        }
        return result;
    }

    /**
     * The view of the type for the element as the base of the hierarchy, null when the provider takes no such element.
     */
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    private static <E extends PsiElement> @Nullable HierarchyTreeStructure createStructure(
        HierarchyProvider<E> provider,
        Project project,
        PsiElement element,
        HierarchyViewType viewType
    ) {
        E target;
        try {
            target = (E) element;
            HierarchyModel<E> model = provider.createModel(project, target);
            if (!model.isApplicableElement(element) || !model.getViewTypes().contains(viewType)) {
                return null;
            }
            return model.createTreeStructure(new HierarchyRequest<>() {
                @Override
                public Project getProject() {
                    return project;
                }

                @Override
                public E getTarget() {
                    return target;
                }

                @Override
                public HierarchyViewType getViewType() {
                    return viewType;
                }

                @Override
                public @Nullable HierarchyScope getScope() {
                    return model.isScopeSupported() ? ALL_SCOPE : null;
                }

                @Override
                public boolean isEnabled(HierarchyOption option) {
                    return option.getDefaultValue();
                }
            });
        }
        catch (ClassCastException e) {
            // the provider is for elements of another kind
            return null;
        }
    }

    /**
     * The providers of the kind for the language, its own first; those of any language last.
     */
    private static List<HierarchyProvider<?>> providers(Project project, HierarchyKind kind, Language language) {
        List<HierarchyProvider<?>> own = new ArrayList<>();
        List<HierarchyProvider<?>> any = new ArrayList<>();
        for (HierarchyProvider<?> provider : project.getApplication().getExtensionList(HierarchyProvider.class)) {
            if (!kind.equals(provider.getKind())) {
                continue;
            }
            Language providerLanguage = provider.getLanguage();
            if (providerLanguage == Language.ANY) {
                any.add(provider);
            }
            else if (language.isKindOf(providerLanguage)) {
                own.add(provider);
            }
        }
        own.addAll(any);
        return own;
    }

    @RequiredReadAction
    private @Nullable HierarchyItem toItem(PsiElement element) {
        Location selection = LspLocations.toLocation(element);
        if (selection == null) {
            return null;
        }

        HierarchyItem item = new HierarchyItem();
        item.uri = selection.uri;
        item.selectionRange = selection.range;
        PsiElement navigation = element.getNavigationElement();
        Location whole = LspLocations.toLocation(navigation.getContainingFile(), navigation.getTextRange());
        item.range = whole != null && whole.uri.equals(selection.uri) ? whole.range : selection.range;

        ItemPresentation presentation = element instanceof NavigationItem navigationItem ? navigationItem.getPresentation() : null;
        String name = element instanceof PsiNamedElement namedElement ? namedElement.getName() : null;
        if (name == null && presentation != null) {
            name = presentation.getPresentableText().get();
        }
        item.name = name == null || name.isEmpty() ? element.getText() : name;
        if (presentation != null) {
            String location = presentation.getLocationString();
            if (location != null && !location.isEmpty()) {
                item.detail = location;
            }
        }

        Integer kind = null;
        LspImageExporter imageExporter = myImageExporter;
        Image icon = presentation == null ? null : presentation.getIcon();
        if (icon != null && imageExporter != null) {
            kind = LspIconKinds.toSymbolKind(imageExporter.toKey(icon));
        }
        item.kind = kind != null ? kind : DEFAULT_KIND;

        long id = myNextItemId.incrementAndGet();
        synchronized (myItems) {
            myItems.put(id, SmartPointerManager.createPointer(element));
        }
        item.data = Map.of(ITEM_ID, id);
        return item;
    }

    private @Nullable SmartPsiElementPointer<PsiElement> findPointer(HierarchyItem item) {
        Object id = item.data == null ? null : item.data.get(ITEM_ID);
        if (!(id instanceof Number number)) {
            return null;
        }
        synchronized (myItems) {
            return myItems.get(number.longValue());
        }
    }
}
