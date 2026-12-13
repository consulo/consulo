// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.log.graph.util;

import consulo.util.collection.primitive.ints.IntStack;
import consulo.versionControlSystem.log.graph.LinearGraph;
import consulo.versionControlSystem.log.graph.LinearGraphUtils;
import consulo.versionControlSystem.log.graph.LiteLinearGraph;

import java.util.Collection;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

public class DfsWalk {
    private static final int NODE_NOT_FOUND = -1;
    private static final int EXIT = -10;

    private final Collection<Integer> myStartNodes;
    private final LiteLinearGraph myGraph;
    private final Flags myVisited;
    private final IntStack myStack = new IntStack();

    public DfsWalk(Collection<Integer> startNodes, LiteLinearGraph graph, Flags visited) {
        myStartNodes = startNodes;
        myGraph = graph;
        myVisited = visited;
    }

    public DfsWalk(Collection<Integer> startNodes, LinearGraph linearGraph) {
        this(startNodes, LinearGraphUtils.asLiteLinearGraph(linearGraph), new BitSetFlags(linearGraph.nodesCount()));
    }

    public void walk(boolean goDown, IntPredicate consumer) {
        for (int start : myStartNodes) {
            if (start < 0) {
                continue;
            }
            if (myVisited.get(start)) {
                continue;
            }
            myVisited.set(start, true);
            if (!consumer.test(start)) {
                return;
            }

            walk(start, myStack, currentNode -> {
                for (int downNode : myGraph.getNodes(currentNode, goDown ? LiteLinearGraph.NodeFilter.DOWN : LiteLinearGraph.NodeFilter.UP)) {
                    if (!myVisited.get(downNode)) {
                        myVisited.set(downNode, true);
                        if (!consumer.test(downNode)) {
                            return EXIT;
                        }
                        return downNode;
                    }
                }

                return NODE_NOT_FOUND;
            });
        }
    }

    private static void walk(int start, IntStack stack, IntUnaryOperator nextNodeFun) {
        stack.push(start);

        while (!stack.isEmpty()) {
            int nextNode = nextNodeFun.applyAsInt(stack.peek());
            if (nextNode == EXIT) {
                return;
            }
            if (nextNode != NODE_NOT_FOUND) {
                stack.push(nextNode);
            }
            else {
                stack.pop();
            }
        }
        stack.clear();
    }
}
