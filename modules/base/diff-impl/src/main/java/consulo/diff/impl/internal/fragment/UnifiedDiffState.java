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

import consulo.diff.internal.LineNumberConvertor;
import consulo.diff.util.LineRange;
import consulo.diff.util.Side;

import java.util.List;

public class UnifiedDiffState {
    private final Side myMasterSide;
    private final CharSequence myText;
    private final List<UnifiedDiffChange> myChanges;
    private final List<HighlightRange> myRanges;
    private final LineNumberConvertor myConvertor;
    private final List<LineRange> myChangedLines;

    public UnifiedDiffState(
        Side masterSide,
        CharSequence text,
        List<UnifiedDiffChange> changes,
        List<HighlightRange> ranges,
        LineNumberConvertor convertor,
        List<LineRange> changedLines
    ) {
        myMasterSide = masterSide;
        myText = text;
        myChanges = changes;
        myRanges = ranges;
        myConvertor = convertor;
        myChangedLines = changedLines;
    }

    public Side getMasterSide() {
        return myMasterSide;
    }

    public CharSequence getText() {
        return myText;
    }

    public List<UnifiedDiffChange> getChanges() {
        return myChanges;
    }

    public List<HighlightRange> getRanges() {
        return myRanges;
    }

    public LineNumberConvertor getConvertor() {
        return myConvertor;
    }

    public List<LineRange> getChangedLines() {
        return myChangedLines;
    }
}
