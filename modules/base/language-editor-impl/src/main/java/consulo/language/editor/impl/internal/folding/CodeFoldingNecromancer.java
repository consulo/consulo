// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.folding;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.internal.FoldingKeys;
import consulo.document.Document;
import consulo.language.editor.folding.CodeFoldingManager;
import consulo.fileEditor.text.CodeFoldingState;
import consulo.language.editor.impl.internal.inlay.VirtualFormattingInlaysInfo;
import consulo.codeEditor.internal.zombie.CleaverNecromancer;
import consulo.codeEditor.internal.zombie.Necropolis;
import consulo.codeEditor.internal.zombie.Recipe;
import consulo.codeEditor.internal.zombie.SpawnRecipe;
import consulo.codeEditor.internal.zombie.TurningRecipe;
import consulo.language.psi.PsiCompiledFile;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@ExtensionImpl
public class CodeFoldingNecromancer extends CleaverNecromancer<CodeFoldingZombie, FoldLimb> {
    private final Project myProject;

    @Inject
    public CodeFoldingNecromancer(Project project, Necropolis necropolis) {
        super(necropolis, "graved-code-folding", CodeFoldingNecromancy.INSTANCE);
        myProject = project;
    }

    @Override
    public boolean enoughMana(Recipe recipe) {
        return true;
    }

    @Override
    public boolean isZombieFriendly(Recipe recipe) {
        return Registry.is("cache.folding.model.on.disk", true);
    }

    @Override
    public List<FoldLimb> cutIntoLimbs(TurningRecipe recipe) {
        List<FoldLimb> limbs = new ArrayList<>();
        for (FoldRegion region : recipe.getEditor().getFoldingModel().getAllFoldRegions()) {
            if (region.getUserData(FoldingKeys.ZOMBIE_REGION_KEY) == null
                && !Boolean.TRUE.equals(region.getUserData(VirtualFormattingInlaysInfo.VISUAL_FORMATTING_ELEMENT_KEY))) {
                limbs.add(FoldLimb.create(region));
            }
        }
        return limbs;
    }

    @Override
    public @Nullable Consumer<Editor> spawnZombie(SpawnRecipe recipe, List<FoldLimb> limbs) {
        if (isNotCompiledFile(recipe.getDocument())) {
            return editor -> {
                EditorEx editorEx = (EditorEx) editor;
                if (editorEx.getFoldingModel().isFoldingEnabled() && !CodeFoldingManagerImpl.isFoldingsInitializedInEditor(editor)) {
                    new CodeFoldingZombie(limbs).applyState(editorEx);
                }
            };
        }
        else {
            Runnable applyOnUi = spawnNoZombie(recipe);
            return applyOnUi == null ? null : editor -> applyOnUi.run();
        }
    }

    @Override
    public @Nullable Runnable spawnNoZombie(SpawnRecipe recipe) {
        CodeFoldingState foldingState = CodeFoldingManager.getInstance(myProject).buildInitialFoldings(recipe.getDocument());
        if (foldingState == null) {
            return null;
        }
        EditorEx editor = recipe.getEditorSupplier().get();
        return () -> {
            if (recipe.isValid(editor)) {
                foldingState.setToEditor(editor);
            }
        };
    }

    private boolean isNotCompiledFile(Document document) {
        PsiFile psiFile = PsiDocumentManager.getInstance(myProject).getPsiFile(document);
        // disable folding cache if there is no following folding pass
        return psiFile != null && !(psiFile instanceof PsiCompiledFile);
    }
}
