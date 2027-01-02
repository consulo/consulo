/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.language.editor.intention;

import consulo.document.util.TextRange;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.internal.InspectionCache;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.internal.QuickFixActionRegistrarImpl;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightInfo;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface QuickFixActionRegistrar {
    
    @Deprecated
    static QuickFixActionRegistrar create(HighlightInfo highlightInfo) {
        return new QuickFixActionRegistrarImpl(highlightInfo);
    }

    
    static QuickFixActionRegistrar create(HighlightInfo.Builder builder) {
        return (fixRange, action, key) -> {
            InspectionCache cache = InspectionCacheService.getInstance().get();

            builder.registerFix(action, List.of(), cache.getDisplayNameByKey(key), fixRange, key);
        };
    }

    default void register(@Nullable QuickFix<? super ProblemDescriptor> action) {
        register(null, action, null);
    }

    void register(@Nullable TextRange fixRange, QuickFix<? super ProblemDescriptor> action, HighlightDisplayKey key);
}
