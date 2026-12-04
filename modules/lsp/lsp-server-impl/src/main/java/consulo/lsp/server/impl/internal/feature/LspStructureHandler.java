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
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.fileEditor.structureView.StructureViewBuilder;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.StructureViewTreeElement;
import consulo.fileEditor.structureView.TreeBasedStructureViewBuilder;
import consulo.fileEditor.structureView.tree.TreeElement;
import consulo.language.editor.structureView.PsiStructureViewFactory;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiNameIdentifierOwner;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.impl.internal.LspImageExporter;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.DocumentSymbol;
import consulo.lsp.server.impl.internal.protocol.StructureNode;
import consulo.lsp.server.impl.internal.protocol.StructureParams;
import consulo.lsp.server.protocol.Range;
import consulo.navigation.ItemPresentation;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.image.Image;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Answers the structure of a file as the structure view of its language builds it: the same nodes, names and icons.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspStructureHandler {
    private static final int MAX_DEPTH = 64;
    private static final int MAX_NODES = 5000;

    private final LspDocumentManager myDocumentManager;
    private final @Nullable LspImageExporter myImageExporter;

    public LspStructureHandler(LspDocumentManager documentManager, @Nullable LspImageExporter imageExporter) {
        myDocumentManager = documentManager;
        myImageExporter = imageExporter;
    }

    public CompletableFuture<List<StructureNode>> handle(StructureParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        Project project = openDocument.getProject();
        return LspActions.run(
            project,
            Coroutine.first(UIAction.<Object, Boolean>apply(ignored -> {
                    Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
                    if (document != null) {
                        PsiDocumentManager.getInstance(project).commitDocument(document);
                    }
                    return document != null;
                }))
                .then(ReadLock.<Boolean, List<StructureNode>>apply(hasDocument -> hasDocument ? build(openDocument) : List.of()))
        );
    }

    /**
     * {@code textDocument/documentSymbol}: the structure of the document as its symbols - the outline, the breadcrumbs
     * and Go to Symbol in Editor of the client. A node which stands for no place of the document gives its children to
     * its parent.
     */
    public CompletableFuture<List<DocumentSymbol>> documentSymbols(StructureParams params) {
        return handle(params).thenApply(nodes -> {
            List<DocumentSymbol> symbols = new ArrayList<>();
            for (StructureNode node : nodes) {
                addSymbols(node, symbols);
            }
            return symbols;
        });
    }

    private static void addSymbols(StructureNode node, List<DocumentSymbol> into) {
        Range range = node.range;
        if (range == null) {
            for (StructureNode child : node.children) {
                addSymbols(child, into);
            }
            return;
        }

        DocumentSymbol symbol = new DocumentSymbol();
        symbol.name = node.name.isEmpty() ? " " : node.name;
        symbol.detail = node.detail;
        Integer kind = LspIconKinds.toSymbolKind(node.consuloIcon);
        symbol.kind = kind != null ? kind : DocumentSymbol.DEFAULT_KIND;
        symbol.range = range;
        symbol.selectionRange = node.selectionRange != null ? node.selectionRange : range;
        for (StructureNode child : node.children) {
            addSymbols(child, symbol.children);
        }
        into.add(symbol);
    }

    @RequiredReadAction
    private List<StructureNode> build(LspOpenDocument openDocument) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
        if (document == null || psiFile == null) {
            return List.of();
        }

        StructureViewBuilder builder = PsiStructureViewFactory.createBuilderForFile(psiFile);
        if (!(builder instanceof TreeBasedStructureViewBuilder treeBuilder)) {
            return List.of();
        }

        StructureViewModel model = treeBuilder.createStructureViewModel(openDocument.getEditor());
        try {
            int[] budget = {MAX_NODES};
            StructureNode root = toNode(model.getRoot(), document, psiFile, 0, budget);
            return treeBuilder.isRootNodeShown() ? List.of(root) : root.children;
        }
        finally {
            Disposer.dispose(model);
        }
    }

    @RequiredReadAction
    private StructureNode toNode(TreeElement element, Document document, PsiFile psiFile, int depth, int[] budget) {
        budget[0]--;

        StructureNode node = new StructureNode();
        ItemPresentation presentation = element.getPresentation();
        node.name = presentation.getPresentableText().get();
        node.detail = presentation.getLocationString();

        Image icon = presentation.getIcon();
        LspImageExporter imageExporter = myImageExporter;
        if (icon != null && imageExporter != null) {
            node.consuloIcon = imageExporter.toKey(icon);
            node.kind = LspIconKinds.toKind(node.consuloIcon);
        }

        if (element instanceof StructureViewTreeElement structureElement
            && structureElement.getValue() instanceof PsiElement psiElement
            && psiElement.isValid()
            && psiElement.getContainingFile() == psiFile) {
            TextRange textRange = psiElement.getTextRange();
            if (textRange != null) {
                int textLength = document.getTextLength();
                Range range = new Range();
                range.start = LspPositions.toPosition(document, Math.min(textRange.getStartOffset(), textLength));
                range.end = LspPositions.toPosition(document, Math.min(textRange.getEndOffset(), textLength));
                node.range = range;

                PsiElement nameIdentifier = psiElement instanceof PsiNameIdentifierOwner owner ? owner.getNameIdentifier() : null;
                TextRange nameRange = nameIdentifier == null ? null : nameIdentifier.getTextRange();
                if (nameRange != null && textRange.contains(nameRange)) {
                    Range selectionRange = new Range();
                    selectionRange.start = LspPositions.toPosition(document, Math.min(nameRange.getStartOffset(), textLength));
                    selectionRange.end = LspPositions.toPosition(document, Math.min(nameRange.getEndOffset(), textLength));
                    node.selectionRange = selectionRange;
                }
            }
        }

        if (depth < MAX_DEPTH) {
            for (TreeElement child : element.getChildren()) {
                if (budget[0] <= 0) {
                    break;
                }
                node.children.add(toNode(child, document, psiFile, depth + 1, budget));
            }
        }
        return node;
    }
}
