// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.folding;

import consulo.codeEditor.EditorEx;
import consulo.codeEditor.FoldRegion;
import consulo.codeEditor.FoldingGroup;
import consulo.codeEditor.FoldingModelEx;
import consulo.codeEditor.internal.FoldingKeys;
import consulo.codeEditor.internal.zombie.LimbedZombie;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class CodeFoldingZombie extends LimbedZombie<FoldLimb> {
    private final List<FoldLimb> myRegions = new ArrayList<>();
    private final Map<Long, List<FoldLimb>> myGroupedRegions = new LinkedHashMap<>();

    CodeFoldingZombie(List<FoldLimb> limbs) {
        super(limbs);
        for (FoldLimb limb : limbs) {
            Long groupId = limb.groupId();
            if (groupId == null) {
                myRegions.add(limb);
            }
            else {
                myGroupedRegions.computeIfAbsent(groupId, id -> new ArrayList<>()).add(limb);
            }
        }
    }

    @RequiredUIAccess
    void applyState(EditorEx editor) {
        UIAccess.assertIsUIThread();
        FoldingModelEx foldingModel = editor.getFoldingModel();
        foldingModel.runBatchFoldingOperationDoNotCollapseCaret(() -> {
            boolean applied1 = applyRegions(foldingModel);
            boolean applied2 = applyGroupedRegions(foldingModel);
            CodeFoldingZombieUtils.setZombieRaised(editor, applied1 || applied2);
        });
        foldingModel.clearDocumentRangesModificationStatus();
    }

    private boolean applyRegions(FoldingModelEx foldingModel) {
        boolean appliedAny = false;
        for (FoldLimb region : myRegions) {
            boolean applied = applyRegion(foldingModel, region, null);
            appliedAny = appliedAny || applied;
        }
        return appliedAny;
    }

    private boolean applyGroupedRegions(FoldingModelEx foldingModel) {
        boolean appliedAny = false;
        for (List<FoldLimb> regions : myGroupedRegions.values()) {
            FoldingGroup group = FoldingGroup.newGroup("zombie-group");
            for (FoldLimb region : regions) {
                boolean applied = applyRegion(foldingModel, region, group);
                appliedAny = appliedAny || applied;
            }
        }
        return appliedAny;
    }

    private static boolean applyRegion(FoldingModelEx foldingModel, FoldLimb regionState, @Nullable FoldingGroup group) {
        FoldRegion region = foldingModel.createFoldRegion(
            regionState.startOffset(),
            regionState.endOffset(),
            regionState.placeholderText(),
            group,
            regionState.neverExpands()
        );
        if (region != null) {
            if (region.isExpanded() != regionState.isExpanded()) {
                region.setExpanded(regionState.isExpanded());
            }
            region.putUserData(FoldingKeys.ZOMBIE_REGION_KEY, true);
            region.putUserData(UpdateFoldRegionsOperation.COLLAPSED_BY_DEFAULT, regionState.isCollapsedByDefault());
            return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "CodeFoldingZombie(regions=" + myRegions.size() + ", groupedRegions=" + myGroupedRegions.size() + ")";
    }
}
