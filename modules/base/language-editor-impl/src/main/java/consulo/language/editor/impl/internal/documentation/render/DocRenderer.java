// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.documentation.render;

import consulo.codeEditor.CustomFoldRegion;
import consulo.codeEditor.CustomFoldRegionRenderer;
import consulo.codeEditor.Editor;
import consulo.codeEditor.markup.GutterIconRenderer;
import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.Document;
import consulo.language.editor.documentation.DocumentationManager;
import consulo.language.editor.documentation.DocumentationManagerProtocol;
import consulo.language.editor.internal.DocumentationManagerHelper;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRunner;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RelativePoint;
import consulo.ui.ex.action.*;
import consulo.util.lang.CharArrayUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Shows a documentation comment as rendered HTML inside a {@link CustomFoldRegion}. What a frontend draws it with is up
 * to {@link DocRenderFrontend}.
 */
public abstract class DocRenderer implements CustomFoldRegionRenderer {
    protected final DocRenderItem myItem;

    protected DocRenderer(DocRenderItem item) {
        myItem = item;
    }

    public DocRenderItem getItem() {
        return myItem;
    }

    /**
     * Drops whatever was kept for the region, before the region is updated.
     */
    protected abstract void invalidate(boolean updateSize, boolean updateContent);

    public void dispose() {
    }

    void update(boolean updateSize, boolean updateContent, @Nullable List<Runnable> foldingTasks) {
        CustomFoldRegion foldRegion = myItem.getFoldRegion();
        if (foldRegion != null) {
            invalidate(updateSize, updateContent);
            Runnable task = foldRegion::update;
            if (foldingTasks == null) {
                task.run();
            }
            else {
                foldingTasks.add(task);
            }
        }
    }

    @Override
    public @Nullable GutterIconRenderer calcGutterIconRenderer(CustomFoldRegion region) {
        assert myItem.getFoldRegion() == region || myItem.getFoldRegion() == null;
        return myItem.calcFoldingGutterIconRenderer();
    }

    @Override
    public ActionGroup getContextMenuGroup(CustomFoldRegion region) {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        fillContextMenu(group);
        group.add(new ToggleRenderingAction(myItem));
        AnAction toggleRenderAllAction = ActionManager.getInstance().getAction("ToggleRenderedDocPresentationForAll");
        if (toggleRenderAllAction != null) {
            group.add(toggleRenderAllAction);
        }
        return group.build();
    }

    protected void fillContextMenu(ActionGroup.Builder group) {
    }

    /**
     * The start of the code the comment is about, or -1 when nothing follows it.
     */
    protected int calcIndentOffset() {
        RangeHighlighter highlighter = myItem.getHighlighter();
        if (highlighter.isValid()) {
            Document document = myItem.getEditor().getDocument();
            int nextLineNumber = document.getLineNumber(highlighter.getEndOffset()) + 1;
            if (nextLineNumber < document.getLineCount()) {
                int lineStartOffset = document.getLineStartOffset(nextLineNumber);
                return CharArrayUtil.shiftForward(document.getImmutableCharSequence(), lineStartOffset, " \t\n");
            }
        }
        return -1;
    }

    /**
     * @param navigate    whether the link leads to the declaration rather than to its documentation
     * @param popupAnchor where the documentation is shown, null for the caret
     */
    @RequiredUIAccess
    protected void activateLink(@Nullable String url, boolean navigate, @Nullable RelativePoint popupAnchor) {
        Editor editor = myItem.getEditor();
        Project project = editor.getProject();
        if (project == null || url == null || !url.startsWith(DocumentationManagerProtocol.PSI_ELEMENT_PROTOCOL)) {
            return;
        }

        RangeHighlighter highlighter = myItem.getHighlighter();
        if (!highlighter.isValid()) {
            return;
        }
        PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(editor.getDocument());
        PsiElement context = file == null ? null : file.findElementAt(highlighter.getStartOffset());
        if (context == null) {
            return;
        }

        String refText = url.substring(DocumentationManagerProtocol.PSI_ELEMENT_PROTOCOL.length());
        int separatorPos = refText.lastIndexOf(DocumentationManagerProtocol.PSI_ELEMENT_PROTOCOL_REF_SEPARATOR);
        if (separatorPos >= 0) {
            refText = refText.substring(0, separatorPos);
        }

        PsiElement target = DocumentationManagerHelper.resolvePsiElementLink(context, refText);
        if (target == null) {
            return;
        }

        if (navigate && target instanceof Navigatable navigatable && navigatable.calcNavigateOptions().canNavigate()) {
            NavigationRunner.navigate(project, navigatable, true);
        }
        else {
            DocumentationManager.getInstance(project).showJavaDocInfo(editor, target, context, popupAnchor);
        }
    }

    public static final class ToggleRenderingAction extends DumbAwareAction {
        private final DocRenderItem item;

        ToggleRenderingAction(DocRenderItem i) {
            copyFrom(ActionManager.getInstance().getAction("ToggleRenderedDocPresentation"));
            item = i;
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            item.toggle();
        }
    }
}
