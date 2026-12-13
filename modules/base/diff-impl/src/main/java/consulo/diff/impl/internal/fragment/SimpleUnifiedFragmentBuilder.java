/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.diff.impl.internal.fragment;

import consulo.diff.fragment.LineFragment;
import consulo.diff.util.Side;
import consulo.document.Document;

import java.util.List;

public class SimpleUnifiedFragmentBuilder extends UnifiedFragmentBuilder {
    public SimpleUnifiedFragmentBuilder(Document document1, Document document2, Side masterSide) {
        super(document1, document2, masterSide);
    }

    public UnifiedDiffState exec(List<LineFragment> fragments) {
        for (LineFragment fragment : fragments) {
            BlockLineRange blockLineRange = processChanged(asLineRange(fragment));

            UnifiedDiffChange change = new UnifiedDiffChange(
                blockLineRange.blockStart,
                blockLineRange.insertedStart,
                blockLineRange.blockEnd,
                fragment
            );
            reportChange(change);
        }
        finishDocuments();

        return new UnifiedDiffState(myMasterSide, myTextBuilder, myChanges, myRanges, myConvertorBuilder.build(), myChangedLines);
    }
}
