/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.language.editor.internal;

import consulo.codeEditor.markup.RangeHighlighter;
import consulo.document.util.TextRange;
import consulo.util.dataholder.Key;
import consulo.util.dataholder.UserDataHolderEx;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cache for highlighters scheduled for removal.
 * You call {@link #recycleHighlighter} to put unused highlighter into the cache
 * and then call {@link #pickupHighlighterFromGarbageBin} (if there is a sudden need for fresh highlighter with specified offsets) to remove it from the cache to re-initialize and re-use.
 * In the end, dispose highlighters left in {@link #forAllInGarbageBin} that nobody picked up and reused.
 */
public class HighlightersRecycler {
    // set when the highlighter is just recycled, but not yet transferred to EDT to change its attributes. used to prevent double recycling the same RH
    private static final Key<Boolean> BEING_RECYCLED_KEY = Key.create("RECYCLED_KEY");

    private final Map<TextRange, List<RangeHighlighter>> myIncinerator = new HashMap<>();

    // return true if RH is successfully recycled, false if race condition intervened
    public boolean recycleHighlighter(RangeHighlighter highlighter) {
        if (highlighter.isValid() && ((UserDataHolderEx) highlighter).replace(BEING_RECYCLED_KEY, null, Boolean.TRUE)) {
            TextRange range = new TextRange(highlighter.getStartOffset(), highlighter.getEndOffset());
            synchronized (myIncinerator) {
                myIncinerator.computeIfAbsent(range, r -> new ArrayList<>()).add(highlighter);
            }
            return true;
        }
        return false;
    }

    // null means no highlighter found in the cache
    public @Nullable RangeHighlighter pickupHighlighterFromGarbageBin(int startOffset, int endOffset, int layer) {
        TextRange range = new TextRange(startOffset, endOffset);
        synchronized (myIncinerator) {
            List<RangeHighlighter> collection = myIncinerator.get(range);
            if (collection != null) {
                for (int i = 0; i < collection.size(); i++) {
                    RangeHighlighter highlighter = collection.get(i);
                    if (highlighter.isValid() && highlighter.getLayer() == layer) {
                        collection.remove(i);
                        if (collection.isEmpty()) {
                            myIncinerator.remove(range);
                        }
                        highlighter.putUserData(BEING_RECYCLED_KEY, null);
                        return highlighter;
                    }
                }
            }
        }
        return null;
    }

    public Collection<? extends RangeHighlighter> forAllInGarbageBin() {
        synchronized (myIncinerator) {
            List<RangeHighlighter> result = new ArrayList<>();
            for (List<RangeHighlighter> list : myIncinerator.values()) {
                result.addAll(list);
            }
            return result;
        }
    }

    // mark all remaining highlighters as not "recycled", to avoid double creation
    public void releaseHighlighters() {
        for (RangeHighlighter highlighter : forAllInGarbageBin()) {
            ((UserDataHolderEx) highlighter).replace(BEING_RECYCLED_KEY, Boolean.TRUE, null);
        }
    }

    public static boolean isBeingRecycled(RangeHighlighter highlighter) {
        return highlighter.getUserData(BEING_RECYCLED_KEY) != null;
    }
}
