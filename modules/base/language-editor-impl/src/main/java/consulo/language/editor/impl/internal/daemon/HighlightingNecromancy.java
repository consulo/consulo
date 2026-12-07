// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.codeEditor.internal.zombie.LimbedNecromancy;
import consulo.codeEditor.markup.HighlighterTargetArea;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

final class HighlightingNecromancy extends LimbedNecromancy<HighlightingZombie, HighlightingLimb> {
    static final HighlightingNecromancy INSTANCE = new HighlightingNecromancy();

    private HighlightingNecromancy() {
        super(3);
    }

    @Override
    protected void writeLimb(DataOutput output, HighlightingLimb limb) throws IOException {
        writeInt(output, limb.startOffset());
        writeInt(output, limb.endOffset());
        writeInt(output, limb.layer());
        writeEnum(output, limb.targetArea());
        writeTextAttributesKey(output, limb.textAttributesKey());
        writeNullable(output, limb.textAttributes(), HighlightingNecromancy::writeTextAttributes);
        writeImageOrNull(output, limb.gutterIcon());
        writeNullable(output, limb.errorStripeColor(), HighlightingNecromancy::writeColor);
        writeBool(output, limb.thinErrorStripeMark());
    }

    @Override
    protected HighlightingLimb readLimb(DataInput input) throws IOException {
        int startOffset = readInt(input);
        int endOffset = readInt(input);
        int layer = readInt(input);
        HighlighterTargetArea target = readEnum(input, HighlighterTargetArea.class);
        TextAttributesKey key = readTextAttributesKey(input);
        TextAttributes attributes = readNullable(input, HighlightingNecromancy::readTextAttributes);
        Image icon = readImageOrNull(input);
        ColorValue errorStripeColor = readNullable(input, HighlightingNecromancy::readColor);
        boolean thinErrorStripeMark = readBool(input);
        return new HighlightingLimb(
            startOffset,
            endOffset,
            layer,
            target,
            key,
            attributes,
            icon,
            errorStripeColor,
            thinErrorStripeMark
        );
    }

    @Override
    public HighlightingZombie formZombie(List<HighlightingLimb> limbs) {
        return new HighlightingZombie(limbs);
    }

    private static void writeTextAttributesKey(DataOutput output, @Nullable TextAttributesKey textAttributesKey) throws IOException {
        writeStringOrNull(output, textAttributesKey == null ? null : textAttributesKey.getExternalName());
    }

    private static @Nullable TextAttributesKey readTextAttributesKey(DataInput input) throws IOException {
        String externalName = readStringOrNull(input);
        return externalName == null ? null : TextAttributesKey.find(externalName);
    }

    private static void writeTextAttributes(DataOutput output, TextAttributes textAttributes) throws IOException {
        writeNullable(output, textAttributes.getForegroundColor(), HighlightingNecromancy::writeColor);
        writeNullable(output, textAttributes.getBackgroundColor(), HighlightingNecromancy::writeColor);
        writeNullable(output, textAttributes.getEffectColor(), HighlightingNecromancy::writeColor);
        writeNullable(output, textAttributes.getErrorStripeColor(), HighlightingNecromancy::writeColor);
        writeNullable(output, textAttributes.getEffectType(), (out, effectType) -> writeEnum(out, effectType));
        writeInt(output, textAttributes.getFontType());
    }

    private static TextAttributes readTextAttributes(DataInput input) throws IOException {
        ColorValue foregroundColor = readNullable(input, HighlightingNecromancy::readColor);
        ColorValue backgroundColor = readNullable(input, HighlightingNecromancy::readColor);
        ColorValue effectColor = readNullable(input, HighlightingNecromancy::readColor);
        ColorValue errorStripeColor = readNullable(input, HighlightingNecromancy::readColor);
        EffectType effectType = readNullable(input, in -> readEnum(in, EffectType.class));
        int fontType = readInt(input);
        TextAttributes textAttributes = new TextAttributes(foregroundColor, backgroundColor, effectColor, effectType, fontType);
        textAttributes.setErrorStripeColor(errorStripeColor);
        return textAttributes;
    }

    private static void writeColor(DataOutput output, ColorValue color) throws IOException {
        writeInt(output, RGBColor.toRGBValue(color.toRGB()));
    }

    private static ColorValue readColor(DataInput input) throws IOException {
        return RGBColor.fromRGBValue(readInt(input));
    }
}
