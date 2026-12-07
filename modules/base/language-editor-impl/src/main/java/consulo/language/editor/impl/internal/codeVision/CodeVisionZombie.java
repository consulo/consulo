// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.codeVision;

import consulo.codeEditor.internal.zombie.LimbedNecromancy;
import consulo.codeEditor.internal.zombie.LimbedZombie;
import consulo.language.editor.codeVision.CodeVisionAnchorKind;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

final class CodeVisionZombie extends LimbedZombie<CodeVisionLimb> {
    private CodeVisionZombie(List<CodeVisionLimb> limbs) {
        super(limbs);
    }

    static final class Necromancy extends LimbedNecromancy<CodeVisionZombie, CodeVisionLimb> {
        static final Necromancy INSTANCE = new Necromancy();

        private Necromancy() {
            super(1);
        }

        @Override
        public CodeVisionZombie formZombie(List<CodeVisionLimb> limbs) {
            return new CodeVisionZombie(limbs);
        }

        @Override
        protected void writeLimb(DataOutput output, CodeVisionLimb limb) throws IOException {
            writeInt(output, limb.offset());
            writeEnum(output, limb.anchor());
            writeString(output, limb.tooltip());
            writeString(output, limb.longPresentation());
            writeString(output, limb.text());
            writeString(output, limb.providerId());
        }

        @Override
        protected CodeVisionLimb readLimb(DataInput input) throws IOException {
            int offset = readInt(input);
            CodeVisionAnchorKind anchor = readEnum(input, CodeVisionAnchorKind.class);
            String tooltip = readString(input);
            String presentation = readString(input);
            String text = readString(input);
            String providerId = readString(input);
            return new CodeVisionLimb(
                offset,
                anchor,
                providerId,
                presentation,
                text,
                tooltip
            );
        }
    }
}
