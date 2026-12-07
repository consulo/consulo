// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.folding;

import consulo.codeEditor.internal.zombie.LimbedNecromancy;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

final class CodeFoldingNecromancy extends LimbedNecromancy<CodeFoldingZombie, FoldLimb> {
    static final CodeFoldingNecromancy INSTANCE = new CodeFoldingNecromancy();

    private CodeFoldingNecromancy() {
        super(1);
    }

    @Override
    public CodeFoldingZombie formZombie(List<FoldLimb> limbs) {
        return new CodeFoldingZombie(limbs);
    }

    @Override
    protected void writeLimb(DataOutput output, FoldLimb limb) throws IOException {
        writeInt(output, limb.startOffset());
        writeInt(output, limb.endOffset());
        writeString(output, limb.placeholderText());
        writeLongOrNull(output, limb.groupId());
        writeBool(output, limb.neverExpands());
        writeBool(output, limb.isExpanded());
        writeBool(output, limb.isCollapsedByDefault());
    }

    @Override
    protected FoldLimb readLimb(DataInput input) throws IOException {
        int startOffset = readInt(input);
        int endOffset = readInt(input);
        String placeholderText = readString(input);
        Long groupId = readLongOrNull(input);
        boolean neverExpands = readBool(input);
        boolean isExpanded = readBool(input);
        boolean isCollapsedByDefault = readBool(input);
        return new FoldLimb(
            startOffset,
            endOffset,
            placeholderText,
            groupId,
            neverExpands,
            isExpanded,
            isCollapsedByDefault
        );
    }
}
