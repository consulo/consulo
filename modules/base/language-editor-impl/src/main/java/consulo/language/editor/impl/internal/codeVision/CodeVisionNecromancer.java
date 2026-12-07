// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.registry.Registry;
import consulo.codeEditor.Editor;
import consulo.codeEditor.Inlay;
import consulo.codeEditor.InlayModel;
import consulo.codeEditor.internal.zombie.CleaverNecromancer;
import consulo.codeEditor.internal.zombie.Necropolis;
import consulo.codeEditor.internal.zombie.Recipe;
import consulo.codeEditor.internal.zombie.SpawnRecipe;
import consulo.codeEditor.internal.zombie.TurningRecipe;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.language.editor.codeVision.CodeVisionAnchorKind;
import consulo.language.editor.codeVision.CodeVisionEntry;
import consulo.language.editor.codeVision.CodeVisionSettings;
import consulo.language.editor.codeVision.DaemonBoundCodeVisionProvider;
import consulo.language.editor.impl.internal.codeVision.ui.model.CodeVisionListData;
import consulo.language.editor.impl.internal.codeVision.ui.renderers.BlockCodeVisionInlayRenderer;
import consulo.language.editor.impl.internal.codeVision.ui.renderers.InlineCodeVisionInlayRenderer;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@ExtensionImpl
public class CodeVisionNecromancer extends CleaverNecromancer<CodeVisionZombie, CodeVisionLimb> {
    private record OffsetAndAnchor(int offset, CodeVisionAnchorKind anchor) {
    }

    @Inject
    public CodeVisionNecromancer(Necropolis necropolis) {
        super(necropolis, "graved-code-vision", CodeVisionZombie.Necromancy.INSTANCE);
    }

    @Override
    public boolean enoughMana(Recipe recipe) {
        return CodeVisionSettings.getInstance().isCodeVisionEnabled();
    }

    @Override
    public boolean isZombieFriendly(Recipe recipe) {
        return Registry.is("cache.inlay.hints.on.disk", true);
    }

    @Override
    public List<CodeVisionLimb> cutIntoLimbs(TurningRecipe recipe) {
        Editor editor = recipe.getEditor();
        InlayModel inlayModel = editor.getInlayModel();
        int textLength = editor.getDocument().getTextLength();
        List<CodeVisionLimb> limbs = new ArrayList<>();
        for (Inlay<?> inlay : inlayModel.getBlockElementsInRange(0, textLength, BlockCodeVisionInlayRenderer.class)) {
            cutIntoLimbs(inlay, limbs);
        }
        for (Inlay<?> inlay : inlayModel.getAfterLineEndElementsInRange(0, textLength, InlineCodeVisionInlayRenderer.class)) {
            cutIntoLimbs(inlay, limbs);
        }
        return limbs;
    }

    private static void cutIntoLimbs(Inlay<?> inlay, List<CodeVisionLimb> limbs) {
        CodeVisionListData data = inlay.getUserData(CodeVisionListData.KEY);
        if (data == null || !inlay.isValid()) {
            return;
        }
        for (CodeVisionEntry entry : data.anchoredLens) {
            // the entries of a zombie are not real, the grave keeps the ones it has
            if (!(entry instanceof ZombieCodeVisionEntry)) {
                limbs.add(CodeVisionLimb.create(inlay.getOffset(), data.anchor, entry));
            }
        }
    }

    @Override
    public @Nullable Consumer<Editor> spawnZombie(SpawnRecipe recipe, List<CodeVisionLimb> limbs) {
        // the settings are of the groups of the providers: "references", "inheritors" and so on
        Map<String, String> providerIdToGroupId = new HashMap<>();
        for (DaemonBoundCodeVisionProvider provider : DaemonBoundCodeVisionProvider.EP_NAME.getExtensionList()) {
            providerIdToGroupId.put(provider.getId(), provider.getGroupId());
        }
        CodeVisionSettings settings = CodeVisionSettings.getInstance();

        Map<OffsetAndAnchor, List<CodeVisionEntry>> entries = new LinkedHashMap<>();
        for (CodeVisionLimb limb : limbs) {
            String groupId = providerIdToGroupId.get(limb.providerId());
            if (groupId == null || !settings.isProviderEnabled(groupId)) {
                continue;
            }
            entries.computeIfAbsent(new OffsetAndAnchor(limb.offset(), limb.anchor()), key -> new ArrayList<>()).add(limb.asEntry());
        }
        if (entries.isEmpty()) {
            return null;
        }
        return editor -> {
            Document document = editor.getDocument();
            int textLength = document.getTextLength();
            InlayModel inlayModel = editor.getInlayModel();
            // the code vision pass could be faster, then its inlays are in the editor already
            if (!inlayModel.getBlockElementsInRange(0, textLength, BlockCodeVisionInlayRenderer.class).isEmpty()
                || !inlayModel.getAfterLineEndElementsInRange(0, textLength, InlineCodeVisionInlayRenderer.class).isEmpty()) {
                return;
            }
            inlayModel.execute(true, () -> {
                for (Map.Entry<OffsetAndAnchor, List<CodeVisionEntry>> entry : entries.entrySet()) {
                    int offset = entry.getKey().offset();
                    if (offset < 0 || offset > textLength) {
                        continue;
                    }
                    TextRange range = new TextRange(offset, offset);
                    if (entry.getKey().anchor() == CodeVisionAnchorKind.Top) {
                        CodeVisionPass.addBlockInlay(editor, inlayModel, offset, range, entry.getValue());
                    }
                    else {
                        CodeVisionPass.addAfterLineEndInlay(editor, inlayModel, offset, range, entry.getValue());
                    }
                }
            });
        };
    }
}
