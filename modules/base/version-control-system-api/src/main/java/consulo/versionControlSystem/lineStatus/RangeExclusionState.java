// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.lineStatus;

import consulo.diff.util.Range;
import consulo.logging.Logger;
import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.Objects;
import java.util.function.Consumer;

public sealed abstract class RangeExclusionState
    permits RangeExclusionState.Included, RangeExclusionState.Excluded, RangeExclusionState.Partial {

    private static final Logger LOG = Logger.getInstance(RangeExclusionState.class);

    public abstract boolean hasExcluded();

    public abstract boolean hasIncluded();

    public static final class Included extends RangeExclusionState {
        public static final Included INSTANCE = new Included();

        private Included() {
        }

        @Override
        public boolean hasExcluded() {
            return false;
        }

        @Override
        public boolean hasIncluded() {
            return true;
        }

        @Override
        public String toString() {
            return "RangeExclusionState.Included";
        }
    }

    public static final class Excluded extends RangeExclusionState {
        public static final Excluded INSTANCE = new Excluded();

        private Excluded() {
        }

        @Override
        public boolean hasExcluded() {
            return true;
        }

        @Override
        public boolean hasIncluded() {
            return false;
        }

        @Override
        public String toString() {
            return "RangeExclusionState.Excluded";
        }
    }

    @FunctionalInterface
    public interface OffsetsConsumer {
        void consume(int start, int end, boolean isIncluded);
    }

    public static final class Partial extends RangeExclusionState {
        private final int myDeletionsCount;
        private final int myAdditionsCount;
        private final BitSet myIncludedDeletions;
        private final BitSet myIncludedAdditions;

        public Partial(int deletionsCount, int additionsCount, BitSet includedDeletions, BitSet includedAdditions) {
            myDeletionsCount = deletionsCount;
            myAdditionsCount = additionsCount;
            myIncludedDeletions = includedDeletions;
            myIncludedAdditions = includedAdditions;

            if (includedAdditions.length() > additionsCount || includedDeletions.length() > deletionsCount) {
                LOG.error("Invalid exclusion state: [" + includedDeletions + " - " + deletionsCount + "] " +
                    "[" + includedAdditions + " - " + additionsCount + "]");
            }
        }

        public int getDeletionsCount() {
            return myDeletionsCount;
        }

        public int getAdditionsCount() {
            return myAdditionsCount;
        }

        @Override
        public boolean hasExcluded() {
            return myIncludedDeletions.nextClearBit(0) < myDeletionsCount ||
                myIncludedAdditions.nextClearBit(0) < myAdditionsCount;
        }

        @Override
        public boolean hasIncluded() {
            return !myIncludedDeletions.isEmpty() || !myIncludedAdditions.isEmpty();
        }

        public int getIncludedDeletionsCount() {
            return myIncludedDeletions.cardinality();
        }

        public int getIncludedAdditionsCount() {
            return myIncludedAdditions.cardinality();
        }

        public void iterateIncludedDeletionRanges(Range blockRange, Consumer<Range> consumer) {
            iterateIncludedRanges(myIncludedDeletions, (start, end) ->
                consumer.accept(new Range(blockRange.start1() + start, blockRange.start1() + end, blockRange.start2(), blockRange.start2())));
        }

        public void iterateIncludedAdditionRanges(Range blockRange, Consumer<Range> consumer) {
            iterateIncludedRanges(myIncludedAdditions, (start, end) ->
                consumer.accept(new Range(blockRange.end1(), blockRange.end1(), blockRange.start2() + start, blockRange.start2() + end)));
        }

        public void iterateAdditionOffsets(OffsetsConsumer consumer) {
            iterateOffsets(myIncludedAdditions, myAdditionsCount, consumer);
        }

        public void iterateDeletionOffsets(OffsetsConsumer consumer) {
            iterateOffsets(myIncludedDeletions, myDeletionsCount, consumer);
        }

        public void copyIncludedInto(BitSet includedDeletions, BitSet includedAdditions) {
            includedDeletions.or(myIncludedDeletions);
            includedAdditions.or(myIncludedAdditions);
        }

        private static void iterateIncludedRanges(BitSet set, RangeConsumer consumer) {
            int index = 0;
            while (true) {
                int nextStart = set.nextSetBit(index);
                if (nextStart == -1) {
                    break;
                }
                int nextEnd = set.nextClearBit(nextStart);
                consumer.consume(nextStart, nextEnd);
                index = nextEnd;
            }
        }

        private static void iterateOffsets(BitSet set, int count, OffsetsConsumer consumer) {
            int index = 0;
            while (true) {
                int nextStart = set.nextSetBit(index);
                if (nextStart == -1) {
                    break;
                }

                if (index < nextStart) {
                    consumer.consume(index, nextStart, false);
                }

                int nextEnd = set.nextClearBit(nextStart);
                consumer.consume(nextStart, nextEnd, true);

                index = nextEnd;
            }

            if (index < count) {
                consumer.consume(index, count, false);
            }
        }

        @Override
        public String toString() {
            return "RangeExclusionState.Partial(" + myIncludedDeletions + " - " + myIncludedAdditions + ")";
        }

        public void validate(int deletionsCount, int additionsCount) {
            if (myDeletionsCount != deletionsCount || myAdditionsCount != additionsCount) {
                LOG.error("Invalid exclusion state: [" + myDeletionsCount + " - " + myDeletionsCount + "] " +
                    "[" + deletionsCount + " - " + additionsCount + "]");
            }
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Partial partial)) {
                return false;
            }
            return myDeletionsCount == partial.myDeletionsCount &&
                myAdditionsCount == partial.myAdditionsCount &&
                myIncludedDeletions.equals(partial.myIncludedDeletions) &&
                myIncludedAdditions.equals(partial.myIncludedAdditions);
        }

        @Override
        public int hashCode() {
            return Objects.hash(myDeletionsCount, myAdditionsCount, myIncludedDeletions, myIncludedAdditions);
        }

        @FunctionalInterface
        private interface RangeConsumer {
            void consume(int start, int end);
        }
    }

    /**
     * Used to display files status
     */
    public int countAffectedVisibleChanges(boolean includedIntoCommitOnly) {
        if (includedIntoCommitOnly) {
            if (this instanceof Excluded) {
                return 0;
            }
            if (this instanceof Included) {
                return 1;
            }
            Partial partial = (Partial) this;
            return partial.getIncludedDeletionsCount() + partial.getIncludedAdditionsCount();
        }
        else {
            if (this instanceof Excluded) {
                return 1;
            }
            if (this instanceof Included) {
                return 1;
            }
            Partial partial = (Partial) this;
            return partial.getDeletionsCount() + partial.getAdditionsCount();
        }
    }
}
