// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.

package consulo.language.editor.intention;

import consulo.annotation.DeprecationInfo;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.internal.InspectionCache;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightInfo;
import consulo.localize.LocalizeValue;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Alexey Kudravtsev
 */
@Deprecated
@DeprecationInfo("Use QuickFix registration via HighlightInfo.Builder")
public final class QuickFixAction {
    private QuickFixAction() {
    }

    public static void registerQuickFixAction(@Nullable HighlightInfo info, @Nullable QuickFix<? super ProblemDescriptor> action, @Nullable HighlightDisplayKey key) {
        registerQuickFixAction(info, null, action, key);
    }

    public static void registerQuickFixAction(@Nullable HighlightInfo info, @Nullable QuickFix<? super ProblemDescriptor> action) {
        registerQuickFixAction(info, null, action);
    }

    /**
     * @deprecated This is used by TeamCity plugin
     */
    @Deprecated
    public static void registerQuickFixAction(@Nullable HighlightInfo info, @Nullable QuickFix<? super ProblemDescriptor> action, @Nullable List<LocalQuickFix> options, LocalizeValue displayName) {
        if (info == null) {
            return;
        }
        info.registerFix(action, options, displayName, null, null);
    }

    public static void registerQuickFixAction(@Nullable HighlightInfo info, @Nullable TextRange fixRange, @Nullable QuickFix<? super ProblemDescriptor> action, @Nullable HighlightDisplayKey key) {
        if (info == null) {
            return;
        }

        InspectionCache cache = InspectionCacheService.getInstance().get();

        info.registerFix(action, null, cache.getDisplayNameByKey(key), fixRange, key);
    }

    public static void registerQuickFixAction(@Nullable HighlightInfo info, @Nullable TextRange fixRange, @Nullable QuickFix<? super ProblemDescriptor> action) {
        if (info == null) {
            return;
        }
        info.registerFix(action, null, LocalizeValue.empty(), fixRange, null);
    }

    public static void registerQuickFixActions(@Nullable HighlightInfo info, @Nullable TextRange fixRange, Iterable<? extends QuickFix<? super ProblemDescriptor>> actions) {
        for (QuickFix<? super ProblemDescriptor> action : actions) {
            registerQuickFixAction(info, fixRange, action);
        }
    }
}
