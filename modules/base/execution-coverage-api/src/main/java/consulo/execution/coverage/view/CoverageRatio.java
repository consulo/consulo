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
package consulo.execution.coverage.view;

/**
 * How much of something is covered. Ordered by the percentage, of equal ones the ratio over more is greater.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
public record CoverageRatio(int covered, int total) implements Comparable<CoverageRatio> {
    /**
     * @return {@code 100} when there is nothing to cover
     */
    public int getPercentage() {
        return total == 0 ? 100 : (int) (100L * covered / total);
    }

    public boolean isFull() {
        return covered >= total;
    }

    @Override
    public int compareTo(CoverageRatio other) {
        int result = Integer.compare(getPercentage(), other.getPercentage());
        return result == 0 ? Integer.compare(total, other.total) : result;
    }

    @Override
    public String toString() {
        return getPercentage() + "% (" + covered + "/" + total + ")";
    }
}
