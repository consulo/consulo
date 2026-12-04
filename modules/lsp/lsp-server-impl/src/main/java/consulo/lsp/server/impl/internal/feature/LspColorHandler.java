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
import consulo.component.extension.ExtensionPoint;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.psi.ElementColorProvider;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspPositions;
import consulo.lsp.server.LspTextDiff;
import consulo.lsp.server.impl.internal.document.LspDocumentManager;
import consulo.lsp.server.impl.internal.document.LspOpenDocument;
import consulo.lsp.server.impl.internal.protocol.ColorInformation;
import consulo.lsp.server.impl.internal.protocol.ColorPresentation;
import consulo.lsp.server.impl.internal.protocol.ColorPresentationParams;
import consulo.lsp.server.impl.internal.protocol.LspColor;
import consulo.lsp.server.impl.internal.protocol.StructureParams;
import consulo.lsp.server.protocol.Range;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.undoRedo.CommandProcessor;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * {@code textDocument/documentColor} and {@code textDocument/colorPresentation}: the colours the code spells out - what
 * the gutter of Consulo shows a swatch for - and the code a colour picked for one of them is written as.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public class LspColorHandler {
    private static final int MAX_COLORS = 2000;

    private final LspDocumentManager myDocumentManager;

    public LspColorHandler(LspDocumentManager documentManager) {
        myDocumentManager = documentManager;
    }

    public CompletableFuture<List<ColorInformation>> documentColors(StructureParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(ReadLock.<Object, List<ColorInformation>>apply(ignored -> collect(openDocument)))
        );
    }

    public CompletableFuture<List<ColorPresentation>> presentations(ColorPresentationParams params) {
        LspOpenDocument openDocument = myDocumentManager.getDocument(params.textDocument.uri);
        if (openDocument == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        return LspActions.run(
            openDocument.getProject(),
            Coroutine.first(UIAction.<Object, List<ColorPresentation>>apply(ignored -> present(openDocument, params)))
        );
    }

    @RequiredReadAction
    private static List<ColorInformation> collect(LspOpenDocument openDocument) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getCachedDocument(openDocument.getFile());
        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        PsiFile psiFile = document == null || !documentManager.isCommitted(document) ? null : documentManager.getPsiFile(document);
        if (document == null || psiFile == null) {
            return List.of();
        }

        ExtensionPoint<ElementColorProvider> point = project.getApplication().getExtensionPoint(ElementColorProvider.class);
        if (!point.hasAnyExtensions()) {
            return List.of();
        }

        List<ColorInformation> result = new ArrayList<>();
        Set<TextRange> seen = new HashSet<>();
        PsiTreeUtil.processElements(psiFile, element -> {
            ColorValue color = point.computeSafeIfAny(provider -> provider.getColorFrom(element));
            TextRange textRange = element.getTextRange();
            if (color != null && textRange != null && seen.add(textRange)) {
                ColorInformation information = new ColorInformation();
                information.range = toRange(document, textRange);
                information.color = toLspColor(color);
                result.add(information);
            }
            return result.size() < MAX_COLORS;
        });
        return result;
    }

    /**
     * The colour is set to the element on a copy of the file, and what that changed is the code the colour is written as.
     */
    @RequiredUIAccess
    private static List<ColorPresentation> present(LspOpenDocument openDocument, ColorPresentationParams params) {
        Project project = openDocument.getProject();
        Document document = FileDocumentManager.getInstance().getDocument(openDocument.getFile());
        if (document == null) {
            return List.of();
        }
        PsiDocumentManager.getInstance(project).commitDocument(document);
        PsiFile psiFile = PsiManager.getInstance(project).findFile(openDocument.getFile());
        if (psiFile == null) {
            return List.of();
        }

        TextRange range = new TextRange(
            LspPositions.toOffset(document, params.range.start),
            LspPositions.toOffset(document, params.range.end)
        );
        PsiFile copy = (PsiFile) psiFile.copy();
        ExtensionPoint<ElementColorProvider> point = project.getApplication().getExtensionPoint(ElementColorProvider.class);
        Map.Entry<PsiElement, ElementColorProvider> target = findColored(copy, range, point);
        if (target == null) {
            return List.of();
        }

        ColorValue color = toColorValue(params.color);
        CommandProcessor.getInstance()
            .newCommand()
            .project(project)
            .inWriteAction()
            .run(() -> target.getValue().setColorTo(target.getKey(), color));

        String oldText = document.getText();
        String newText = copy.getText();
        LspTextDiff diff = LspTextDiff.of(oldText, newText);
        if (diff == null) {
            return List.of();
        }

        ColorPresentation presentation = new ColorPresentation();
        int newEnd = range.getEndOffset() + newText.length() - oldText.length();
        presentation.label = newEnd >= range.getStartOffset() && newEnd <= newText.length()
            ? newText.substring(range.getStartOffset(), newEnd)
            : diff.newFragment();
        presentation.textEdit = diff.toEdit(document);
        return List.of(presentation);
    }

    /**
     * The element of the range a provider tells a colour of: the one the swatch was shown for.
     */
    @RequiredReadAction
    private static Map.@Nullable Entry<PsiElement, ElementColorProvider> findColored(
        PsiFile file,
        TextRange range,
        ExtensionPoint<ElementColorProvider> point
    ) {
        PsiElement element = file.findElementAt(range.getStartOffset());
        while (element != null && !(element instanceof PsiFile)) {
            TextRange textRange = element.getTextRange();
            if (textRange == null || textRange.getLength() > range.getLength()) {
                return null;
            }
            if (textRange.equals(range)) {
                PsiElement candidate = element;
                ElementColorProvider provider = point.computeSafeIfAny(it -> it.getColorFrom(candidate) != null ? it : null);
                if (provider != null) {
                    return Map.entry(candidate, provider);
                }
            }
            element = element.getParent();
        }
        return null;
    }

    private static Range toRange(Document document, TextRange textRange) {
        Range range = new Range();
        range.start = LspPositions.toPosition(document, textRange.getStartOffset());
        range.end = LspPositions.toPosition(document, textRange.getEndOffset());
        return range;
    }

    private static LspColor toLspColor(ColorValue color) {
        RGBColor rgb = color.toRGB();
        LspColor result = new LspColor();
        result.red = rgb.getRed() / 255.0;
        result.green = rgb.getGreen() / 255.0;
        result.blue = rgb.getBlue() / 255.0;
        result.alpha = rgb.getAlpha() / 255.0;
        return result;
    }

    private static ColorValue toColorValue(LspColor color) {
        return new RGBColor(
            toComponent(color.red),
            toComponent(color.green),
            toComponent(color.blue),
            toComponent(color.alpha)
        );
    }

    private static int toComponent(double value) {
        return (int) Math.round(Math.max(0, Math.min(1, value)) * 255);
    }
}
