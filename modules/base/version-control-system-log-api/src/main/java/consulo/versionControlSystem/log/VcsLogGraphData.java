// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.log;

import consulo.versionControlSystem.log.graph.PermanentGraph;
import consulo.virtualFileSystem.VirtualFile;

import java.util.Map;

/**
 * Previously known as `DataPack`.
 * Represents the graph data for all VCS log instances of the VcsLogManager regardless of the filters set.
 */
public interface VcsLogGraphData {
    Map<VirtualFile, VcsLogProvider> getLogProviders();

    PermanentGraph<Integer> getPermanentGraph();

    VcsLogRefs getRefsModel();

    boolean isFull();
}
