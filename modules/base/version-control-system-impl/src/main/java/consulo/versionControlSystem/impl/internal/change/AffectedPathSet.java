// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.platform.Platform;
import consulo.util.collection.HashingStrategy;
import consulo.util.collection.Sets;
import consulo.util.io.PathUtil;
import consulo.util.lang.ThreeState;
import consulo.versionControlSystem.FilePath;

import java.util.Collection;
import java.util.Set;

class AffectedPathSet {
    private final Set<String> myDirectParents = createPathSet();
    private final Set<String> myAllPaths = createPathSet();

    AffectedPathSet(Collection<FilePath> paths) {
        for (FilePath path : paths) {
            add(path);
        }
    }

    private static Set<String> createPathSet() {
        return Platform.current().fs().isCaseSensitive()
            ? Sets.newHashSet(HashingStrategy.canonical())
            : Sets.newHashSet(HashingStrategy.caseInsensitive());
    }

    private void add(FilePath filePath) {
        String parent = PathUtil.getParentPath(filePath.getPath());
        if (parent.isEmpty()) {
            return;
        }

        myDirectParents.add(parent);

        while (!parent.isEmpty()) {
            boolean wasAdded = myAllPaths.add(parent);
            if (!wasAdded) {
                break;
            }
            parent = PathUtil.getParentPath(parent);
        }
    }

    public ThreeState haveChangesUnder(FilePath filePath) {
        String path = filePath.getPath();
        if (myDirectParents.contains(path)) {
            return ThreeState.YES;
        }
        if (myAllPaths.contains(path)) {
            return ThreeState.UNSURE;
        }
        return ThreeState.NO;
    }
}
