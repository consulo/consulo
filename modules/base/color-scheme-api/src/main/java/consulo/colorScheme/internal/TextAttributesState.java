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
package consulo.colorScheme.internal;

import com.dslplatform.json.CompiledJson;
import com.dslplatform.json.JsonAttribute;
import consulo.colorScheme.EffectType;
import consulo.colorScheme.TextAttributes;
import consulo.logging.Logger;
import consulo.ui.color.ColorValue;
import consulo.ui.color.RGBColor;
import consulo.ui.font.Font;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;

/**
 * Text attributes as they are saved, only what is set is there. Colors are six hexadecimal digits.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@CompiledJson(objectFormatPolicy = CompiledJson.ObjectFormatPolicy.MINIMAL)
public class TextAttributesState {
    private static final Logger LOG = Logger.getInstance(TextAttributesState.class);

    private static final String NO_EFFECT = "none";

    /**
     * In a color scheme: the attributes are not set here, the ones of this key are used, whatever the parent scheme says.
     */
    @JsonAttribute(index = 10)
    public @Nullable String inherit;

    @JsonAttribute(index = 11)
    public @Nullable String foreground;

    @JsonAttribute(index = 12)
    public @Nullable String background;

    @JsonAttribute(index = 13)
    public @Nullable Boolean bold;

    @JsonAttribute(index = 14)
    public @Nullable Boolean italic;

    @JsonAttribute(index = 15)
    public @Nullable String effect;

    @JsonAttribute(index = 16)
    public @Nullable String effectColor;

    @JsonAttribute(index = 17)
    public @Nullable String errorStripe;

    public static TextAttributesState inherit(String key) {
        TextAttributesState state = new TextAttributesState();
        state.inherit = key;
        return state;
    }

    public static TextAttributesState of(TextAttributes attributes) {
        TextAttributesState state = new TextAttributesState();
        state.foreground = toText(attributes.getForegroundColor());
        state.background = toText(attributes.getBackgroundColor());
        int fontType = attributes.getFontType();
        state.bold = (fontType & Font.BOLD) == 0 ? null : Boolean.TRUE;
        state.italic = (fontType & Font.ITALIC) == 0 ? null : Boolean.TRUE;
        state.effectColor = toText(attributes.getEffectColor());
        // an effect without a color is not drawn
        state.effect = state.effectColor == null ? null : toText(attributes.getEffectType());
        state.errorStripe = toText(attributes.getErrorStripeColor());
        return state;
    }

    public TextAttributes toAttributes() {
        TextAttributes attributes = new TextAttributes();
        int fontType = (Boolean.TRUE.equals(bold) ? Font.BOLD : Font.PLAIN) | (Boolean.TRUE.equals(italic) ? Font.ITALIC : Font.PLAIN);
        attributes.setAttributes(
            toColor(foreground),
            toColor(background),
            toColor(effectColor),
            toColor(errorStripe),
            toEffectType(effect),
            fontType
        );
        // nothing is set on purpose, a fallback is not looked for
        attributes.setEnforceEmpty(inherit == null && attributes.isEmpty());
        return attributes;
    }

    public static @Nullable String toText(@Nullable ColorValue color) {
        return color == null ? null : String.format(Locale.ROOT, "%06x", RGBColor.toRGBValue(color.toRGB()) & 0xFFFFFF);
    }

    public static @Nullable ColorValue toColor(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return RGBColor.fromRGBValue(Integer.parseInt(text.trim(), 16));
        }
        catch (NumberFormatException e) {
            LOG.warn("Not a color: " + text);
            return null;
        }
    }

    public static String toText(@Nullable EffectType type) {
        if (type == null) {
            return NO_EFFECT;
        }
        return switch (type) {
            case BOXED -> "box";
            case LINE_UNDERSCORE -> "underline";
            case WAVE_UNDERSCORE -> "wave";
            case STRIKEOUT -> "strikeout";
            case BOLD_LINE_UNDERSCORE -> "boldUnderline";
            case BOLD_DOTTED_LINE -> "dottedUnderline";
            case SEARCH_MATCH -> "searchMatch";
            case ROUNDED_BOX -> "roundedBox";
            case SLIGHTLY_WIDER_BOX -> "widerBox";
            case FADED -> "faded";
        };
    }

    private static @Nullable EffectType toEffectType(@Nullable String text) {
        if (text == null) {
            return EffectType.BOXED;
        }
        for (EffectType type : EffectType.values()) {
            if (toText(type).equals(text)) {
                return type;
            }
        }
        return null;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        return o == this
            || o instanceof TextAttributesState that
            && Objects.equals(inherit, that.inherit)
            && Objects.equals(foreground, that.foreground)
            && Objects.equals(background, that.background)
            && Objects.equals(bold, that.bold)
            && Objects.equals(italic, that.italic)
            && Objects.equals(effect, that.effect)
            && Objects.equals(effectColor, that.effectColor)
            && Objects.equals(errorStripe, that.errorStripe);
    }

    @Override
    public int hashCode() {
        return Objects.hash(inherit, foreground, background, bold, italic, effect, effectColor, errorStripe);
    }
}
