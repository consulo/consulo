// Copyright 2000-2021 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.project.ui.view.tree;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class AbstractTreeNodeCache<K, V extends AbstractTreeNode<?>> {
    private final AbstractTreeNode<?> myParent;
    private final Function<K, @Nullable V> myProducer;
    private final Map<K, V> myNodes = new HashMap<>();

    public AbstractTreeNodeCache(AbstractTreeNode<?> parent, Function<K, @Nullable V> producer) {
        myParent = parent;
        myProducer = producer;
    }

    public synchronized List<V> getNodes(Collection<? extends K> keys) {
        myNodes.values().forEach(node -> node.setParent(null)); // mark all cached nodes as invalid
        List<V> children = new ArrayList<>();
        for (K key : keys) {
            V node = myNodes.computeIfAbsent(key, myProducer);
            if (node != null) {
                children.add(node);
            }
        }
        children.forEach(node -> node.setParent(myParent)); // mark all computed nodes as valid
        myNodes.values().removeIf(node -> node.getParent() == null); // remove invalid nodes
        return children;
    }
}
