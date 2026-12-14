// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.highlight;

import consulo.codeEditor.HighlighterColors;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.document.util.TextRange;
import consulo.language.editor.impl.internal.rawHighlight.HighlightInfoImpl;
import consulo.language.editor.internal.LayeredTextAttributes;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import org.jspecify.annotations.Nullable;

import java.util.List;

final class InjectedLanguageFragmentSyntaxUtil {
    static List<HighlightInfo> addSyntaxInjectedFragmentInfo(
        EditorColorsScheme scheme,
        TextRange hostRange,
        TextAttributesKey[] keys,
        @Nullable Object toolId
    ) {
        if (hostRange.isEmpty()) {
            return List.of();
        }
        // erase marker to override hosts colors
        HighlightInfoImpl eraseInfo = (HighlightInfoImpl) HighlightInfoImpl.newHighlightInfo(HighlightInfoType.INJECTED_LANGUAGE_FRAGMENT)
            .range(hostRange)
            .textAttributes(TextAttributes.ERASE_MARKER)
            .createUnconditionally();
        eraseInfo.toolId = toolId;
        eraseInfo.setFromInjection(true);
        if (toolId != null) {
            eraseInfo.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
        }
        LayeredTextAttributes injectedAttributes = LayeredTextAttributes.create(scheme, keys);
        if (injectedAttributes.isEmpty() || keys.length == 1 && keys[0] == HighlighterColors.TEXT) {
            // nothing to add
            return List.of(eraseInfo);
        }

        HighlightInfoImpl injectedInfo = (HighlightInfoImpl) HighlightInfoImpl.newHighlightInfo(HighlightInfoType.INJECTED_LANGUAGE_FRAGMENT)
            .range(hostRange)
            .textAttributes(injectedAttributes)
            .createUnconditionally();
        injectedInfo.toolId = toolId;
        injectedInfo.setFromInjection(true);
        if (toolId != null) {
            injectedInfo.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
        }
        return List.of(eraseInfo, injectedInfo);
    }

    static List<HighlightInfo> addSyntaxInjectedFragmentInfo(
        EditorColorsScheme scheme,
        TextRange hostRange,
        @Nullable TextAttributes attributes,
        @Nullable Object toolId
    ) {
        if (hostRange.isEmpty()) {
            return List.of();
        }
        // erase marker to override hosts colors
        HighlightInfoImpl eraseInfo = (HighlightInfoImpl) HighlightInfoImpl.newHighlightInfo(HighlightInfoType.INJECTED_LANGUAGE_FRAGMENT)
            .range(hostRange)
            .textAttributes(TextAttributes.ERASE_MARKER)
            .createUnconditionally();
        eraseInfo.toolId = toolId;
        eraseInfo.setFromInjection(true);
        if (toolId != null) {
            eraseInfo.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
        }
        if (attributes == null || attributes.isEmpty() || attributes.equals(scheme.getAttributes(HighlighterColors.TEXT))) {
            // nothing to add
            return List.of(eraseInfo);
        }

        // force attribute colors to override host' ones
        TextAttributes forcedAttributes = new TextAttributes(
            attributes.getForegroundColor(),
            attributes.getBackgroundColor(),
            attributes.getEffectColor(),
            attributes.getEffectType(),
            attributes.getFontType()
        );
        HighlightInfoImpl injectedInfo = (HighlightInfoImpl) HighlightInfoImpl.newHighlightInfo(HighlightInfoType.INJECTED_LANGUAGE_FRAGMENT)
            .range(hostRange)
            .textAttributes(forcedAttributes)
            .createUnconditionally();
        injectedInfo.toolId = toolId;
        injectedInfo.setFromInjection(true);
        if (toolId != null) {
            injectedInfo.setGroup(HighlightInfoUpdaterImpl.MANAGED_HIGHLIGHT_INFO_GROUP);
        }
        return List.of(eraseInfo, injectedInfo);
    }
}
