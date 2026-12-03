/*
 * Copyright 2013-2024 consulo.io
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
package consulo.externalService.impl.internal.update;

import consulo.application.progress.DelegatingProgressIndicator;
import consulo.application.progress.ProgressIndicator;

/**
 * Maps the progress of one download into its share of the whole install - the shares follow the size of what is
 * downloaded, so a big platform archive takes the most of the bar, not the same part as a tiny plugin.
 *
 * @author VISTALL
 * @since 2024-06-30
 */
public class CompositePluginInstallIndicator extends DelegatingProgressIndicator {
    private final double myStart;
    private final double myShare;

    /**
     * @param start where this download begins in the whole progress, from 0 to 1
     * @param share how much of the whole progress this download takes, from 0 to 1
     */
    public CompositePluginInstallIndicator(ProgressIndicator progressIndicator, double start, double share) {
        super(progressIndicator);
        myStart = start;
        myShare = share;
    }

    /**
     * The shares of downloads of the given sizes - a size not known ({@code <= 0}) counts as the average of the known
     * ones, and if none is known, every download takes the same share.
     */
    public static double[] shares(long[] sizes) {
        double[] shares = new double[sizes.length];
        if (sizes.length == 0) {
            return shares;
        }

        long knownTotal = 0;
        int knownCount = 0;
        for (long size : sizes) {
            if (size > 0) {
                knownTotal += size;
                knownCount++;
            }
        }

        double unknownSize = knownCount == 0 ? 1 : (double) knownTotal / knownCount;
        double total = 0;
        for (int i = 0; i < sizes.length; i++) {
            shares[i] = sizes[i] > 0 ? sizes[i] : unknownSize;
            total += shares[i];
        }

        for (int i = 0; i < shares.length; i++) {
            shares[i] /= total;
        }
        return shares;
    }

    @Override
    public void setFraction(double fraction) {
        double f = myStart + myShare * Math.max(0, Math.min(1, fraction));

        getOriginalProgressIndicator().setFraction(Math.min(1, f));
    }
}
