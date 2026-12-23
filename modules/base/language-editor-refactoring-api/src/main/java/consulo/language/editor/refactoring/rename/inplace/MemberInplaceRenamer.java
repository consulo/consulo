/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.rename.inplace;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.RealEditor;
import consulo.content.scope.SearchScope;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.language.editor.TargetElementUtil;
import consulo.language.editor.inject.EditorWindow;
import consulo.language.editor.refactoring.rename.AutomaticRenamerFactory;
import consulo.language.editor.refactoring.rename.RenameProcessor;
import consulo.language.editor.refactoring.rename.RenamePsiElementProcessor;
import consulo.language.editor.refactoring.util.TextOccurrencesUtil;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.TemplateState;
import consulo.language.inject.InjectedLanguageManager;
import consulo.language.psi.*;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.content.scope.ProjectScopes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.FinishMarkAction;
import consulo.undoRedo.StartMarkAction;
import consulo.util.lang.Comparing;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * @author anna
 * @since 2011-11-09
 */
public class MemberInplaceRenamer extends VariableInplaceRenamer {
    private final PsiElement mySubstituted;
    private RangeMarker mySubstitutedRange;

    @RequiredReadAction
    public MemberInplaceRenamer(PsiNamedElement elementToRename, PsiElement substituted, Editor editor) {
        this(elementToRename, substituted, editor, elementToRename.getName(), elementToRename.getName());
    }

    @RequiredReadAction
    public MemberInplaceRenamer(
        PsiNamedElement elementToRename,
        PsiElement substituted,
        Editor editor,
        String initialName,
        String oldName
    ) {
        super(elementToRename, editor, elementToRename.getProject(), initialName, oldName);
        mySubstituted = substituted;
        if (mySubstituted != null && mySubstituted != myElementToRename && mySubstituted.getTextRange() != null) {
            PsiFile containingFile = mySubstituted.getContainingFile();
            if (!notSameFile(containingFile.getVirtualFile(), containingFile)) {
                mySubstitutedRange = myEditor.getDocument().createRangeMarker(mySubstituted.getTextRange());
            }
        }
        else {
            mySubstitutedRange = null;
        }

        showDialogAdvertisement("RenameElement");
    }

    @Override
    @RequiredReadAction
    protected VariableInplaceRenamer createInplaceRenamerToRestart(PsiNamedElement variable, Editor editor, String initialName) {
        return new MemberInplaceRenamer(variable, getSubstituted(), editor, initialName, myOldName);
    }

    @Override
    @RequiredReadAction
    protected boolean acceptReference(PsiReference reference) {
        PsiElement element = reference.getElement();
        TextRange textRange = getRangeToRename(reference);
        String referenceText = textRange.substring(element.getText());
        return Comparing.strEqual(referenceText, myElementToRename.getName());
    }

    @Override
    protected PsiElement checkLocalScope() {
        PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
        if (currentFile != null) {
            return currentFile;
        }
        return super.checkLocalScope();
    }

    @Override
    @RequiredReadAction
    protected PsiElement getNameIdentifier() {
        PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
        if (currentFile == myElementToRename.getContainingFile()) {
            return super.getNameIdentifier();
        }
        if (currentFile != null) {
            int offset = myEditor.getCaretModel().getOffset();
            offset = TargetElementUtil.adjustOffset(currentFile, myEditor.getDocument(), offset);
            PsiElement elementAt = currentFile.findElementAt(offset);
            if (elementAt != null) {
                PsiElement referenceExpression = elementAt.getParent();
                if (referenceExpression != null) {
                    PsiReference reference = referenceExpression.getReference();
                    if (reference != null && reference.resolve() == myElementToRename) {
                        return elementAt;
                    }
                }
            }
            return null;
        }
        return null;
    }

    @Override
    protected void showDialogAdvertisement(@Nullable String actionId) {
        initPopupOptionsAdvertisement();
    }

    @Override
    @RequiredReadAction
    protected Collection<PsiReference> collectRefs(SearchScope referencesSearchScope) {
        ArrayList<PsiReference> references = new ArrayList<>(super.collectRefs(referencesSearchScope));
        PsiNamedElement variable = getVariable();
        if (variable != null) {
            PsiElement substituted = getSubstituted();
            if (substituted != null && substituted != variable) {
                references.addAll(ReferencesSearch.search(substituted, referencesSearchScope, false).findAll());
            }
        }
        return references;
    }

    @Override
    protected boolean notSameFile(@Nullable VirtualFile file, PsiFile containingFile) {
        PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
        if (currentFile == null) {
            return true;
        }
        InjectedLanguageManager manager = InjectedLanguageManager.getInstance(containingFile.getProject());
        return manager.getTopLevelFile(containingFile) != manager.getTopLevelFile(currentFile);
    }

    @Override
    protected SearchScope getReferencesSearchScope(VirtualFile file) {
        PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
        return currentFile != null ? new LocalSearchScope(currentFile)
            : ProjectScopes.getProjectScope(myProject);
    }

    @Override
    @RequiredReadAction
    protected boolean appendAdditionalElement(Collection<PsiReference> refs, Collection<Pair<PsiElement, TextRange>> stringUsages) {
        boolean showChooser = true;
        PsiNamedElement variable = getVariable();
        if (variable != null) {
            PsiElement substituted = getSubstituted();
            if (substituted != null) {
                appendAdditionalElement(stringUsages, variable, substituted);
                RenamePsiElementProcessor processor = RenamePsiElementProcessor.forElement(substituted);
                Map<PsiElement, String> allRenames = new HashMap<>();
                PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
                processor.prepareRenaming(substituted, "", allRenames, new LocalSearchScope(currentFile));
                for (PsiElement element : allRenames.keySet()) {
                    appendAdditionalElement(stringUsages, variable, element);
                }
            }
        }
        return showChooser;
    }

    @Override
    protected boolean shouldCreateSnapshot() {
        return false;
    }

    @RequiredReadAction
    private void appendAdditionalElement(
        Collection<Pair<PsiElement, TextRange>> stringUsages,
        PsiNamedElement variable,
        PsiElement element
    ) {
        if (element != variable && element instanceof PsiNameIdentifierOwner nameIdentifierOwner &&
            !notSameFile(null, element.getContainingFile())) {
            PsiElement identifier = nameIdentifierOwner.getNameIdentifier();
            if (identifier != null) {
                stringUsages.add(Pair.create(identifier, new TextRange(0, identifier.getTextLength())));
            }
        }
    }

    @Override
    @RequiredUIAccess
    protected void performRefactoringRename(String newName, StartMarkAction markAction) {
        CompletableFuture<?> renamed = CompletableFuture.completedFuture(null);
        try {
            PsiNamedElement variable = getVariable();
            if (variable != null && !newName.equals(myOldName) && isIdentifier(newName, variable.getLanguage())) {
                PsiElement substituted = getSubstituted();
                if (substituted != null) {
                    // the rename runs its own command once its questions are answered
                    renamed = performRenameInner(substituted, newName);
                }
            }
        }
        finally {
            renamed.whenCompleteAsync((result, error) -> {
                try {
                    restoreCaretOffsetAfterRename();
                    ((RealEditor) EditorWindow.getTopLevelEditor(myEditor)).stopDumbLater();
                }
                finally {
                    FinishMarkAction.finish(myProject, myEditor.getDocument(), markAction);
                }
            }, UIAccess.current());
        }
    }

    /**
     * @return completes on the UI thread once the rename is over
     */
    @RequiredUIAccess
    protected CompletableFuture<Boolean> performRenameInner(PsiElement element, String newName) {
        RenameProcessor renameProcessor = createRenameProcessor(element, newName);
        for (AutomaticRenamerFactory factory : AutomaticRenamerFactory.EP_NAME.getExtensionList()) {
            if (factory.getOptionName().isNotEmpty() && factory.isEnabled() && factory.isApplicable(element)) {
                renameProcessor.addRenamerFactory(factory);
            }
        }
        return renameProcessor.runAsync();
    }

    protected RenameProcessor createRenameProcessor(PsiElement element, String newName) {
        return new MyRenameProcessor(element, newName);
    }

    protected void restoreCaretOffsetAfterRename() {
        if (myBeforeRevert != null) {
            myEditor.getCaretModel().moveToOffset(myBeforeRevert.getEndOffset());
            myBeforeRevert.dispose();
        }
    }

    @Override
    @RequiredReadAction
    protected void collectAdditionalElementsToRename(List<Pair<PsiElement, TextRange>> stringUsages) {
        if (!RenamePsiElementProcessor.forElement(myElementToRename).isToSearchInComments(myElementToRename)) {
            return;
        }
        String stringToSearch = myElementToRename.getName();
        PsiFile currentFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
        if (!StringUtil.isEmptyOrSpaces(stringToSearch) && currentFile != null) {
            TextOccurrencesUtil.processUsagesInStringsAndComments(
                myElementToRename,
                GlobalSearchScope.fileScope(currentFile),
                stringToSearch,
                true,
                (psiElement, textRange) -> {
                    stringUsages.add(Pair.create(psiElement, textRange));
                    return true;
                }
            );
        }
    }

    @Override
    @RequiredUIAccess
    protected void navigateToAlreadyStarted(Document oldDocument, int exitCode) {
        super.navigateToAlreadyStarted(oldDocument, exitCode);
        ((RealEditor) EditorWindow.getTopLevelEditor(myEditor)).stopDumbLater();
    }

    @Override
    @RequiredUIAccess
    protected void revertStateOnFinish() {
        Editor editor = EditorWindow.getTopLevelEditor(myEditor);
        if (editor == FileEditorManager.getInstance(myProject).getSelectedTextEditor()) {
            ((RealEditor)editor).startDumb();
        }
        revertState();
    }

    @RequiredReadAction
    public @Nullable PsiElement getSubstituted() {
        if (mySubstituted != null && mySubstituted.isValid()) {
            if (mySubstituted instanceof PsiNameIdentifierOwner nameIdentifierOwner) {
                if (Comparing.strEqual(myOldName, nameIdentifierOwner.getName())) {
                    return mySubstituted;
                }

                RangeMarker rangeMarker = mySubstitutedRange != null ? mySubstitutedRange : myRenameOffset;
                if (rangeMarker != null) {
                    return PsiTreeUtil.getParentOfType(
                        mySubstituted.getContainingFile().findElementAt(rangeMarker.getStartOffset()),
                        PsiNameIdentifierOwner.class
                    );
                }
            }
            return mySubstituted;
        }
        if (mySubstitutedRange != null) {
            PsiFile psiFile = PsiDocumentManager.getInstance(myProject).getPsiFile(myEditor.getDocument());
            if (psiFile != null) {
                return PsiTreeUtil.getParentOfType(
                    psiFile.findElementAt(mySubstitutedRange.getStartOffset()),
                    PsiNameIdentifierOwner.class
                );
            }
        }
        return getVariable();
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    public void afterTemplateStart() {
        super.afterTemplateStart();
        TemplateState templateState = TemplateManager.getInstance(myProject).getTemplateState(EditorWindow.getTopLevelEditor(myEditor));
        PsiNamedElement variable = getVariable();
        if (templateState == null || variable == null) {
            return;
        }
        TextRange variableRange = templateState.getCurrentVariableRange();
        if (variableRange == null) {
            return;
        }

        Runnable restartCallback = () -> {
            TemplateState state = TemplateManager.getInstance(myProject).getTemplateState(EditorWindow.getTopLevelEditor(myEditor));
            PsiNamedElement var = getVariable();
            if (state == null || var == null) {
                return;
            }
            String insertedName = var.getName();
            Editor editor = state.getEditor();
            state.gotoEnd(true);
            createInplaceRenamerToRestart(var, editor, insertedName).performInplaceRefactoring(new LinkedHashSet<>());
        };
        TemplateInlayUtil.createRenameSettingsInlay(templateState, variableRange.getEndOffset(), variable, restartCallback);
    }

    protected class MyRenameProcessor extends RenameProcessor {
        public MyRenameProcessor(PsiElement element, String newName) {
            this(element, newName, RenamePsiElementProcessor.forElement(element));
        }

        public MyRenameProcessor(PsiElement element, String newName, RenamePsiElementProcessor elementProcessor) {
            super(
                MemberInplaceRenamer.this.myProject,
                element,
                newName,
                elementProcessor.isToSearchInComments(element),
                elementProcessor.isToSearchForTextOccurrences(element) && TextOccurrencesUtil.isSearchTextOccurencesEnabled(element)
            );
        }

        @Override
        protected @Nullable String getRefactoringId() {
            return "refactoring.inplace.rename";
        }
    }
}
