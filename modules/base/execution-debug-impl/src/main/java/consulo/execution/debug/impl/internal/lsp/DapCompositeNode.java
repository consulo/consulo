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
package consulo.execution.debug.impl.internal.lsp;

import consulo.execution.debug.frame.XCompositeNode;
import consulo.execution.debug.frame.XDebuggerTreeNodeHyperlink;
import consulo.execution.debug.frame.XValue;
import consulo.execution.debug.frame.XValueChildrenList;
import consulo.localize.LocalizeValue;
import consulo.ui.ex.SimpleTextAttributes;
import consulo.ui.image.Image;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Collects the children of a value, or of the variables of a frame.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
final class DapCompositeNode implements XCompositeNode {
    final CompletableFuture<List<Pair<String, XValue>>> myResult = new CompletableFuture<>();
    private final List<Pair<String, XValue>> myChildren = new ArrayList<>();

    @Override
    public void addChildren(XValueChildrenList children, boolean last) {
        synchronized (myChildren) {
            for (int i = 0; i < children.size(); i++) {
                myChildren.add(Pair.create(children.getName(i), children.getValue(i)));
            }
            if (last) {
                done();
            }
        }
    }

    @Override
    public void tooManyChildren(int remaining) {
        synchronized (myChildren) {
            done();
        }
    }

    @Override
    public void setAlreadySorted(boolean alreadySorted) {
    }

    @Override
    public void setErrorMessage(LocalizeValue errorMessage, @Nullable XDebuggerTreeNodeHyperlink link) {
        synchronized (myChildren) {
            done();
        }
    }

    @Override
    public void setMessage(
        LocalizeValue message,
        @Nullable Image icon,
        SimpleTextAttributes attributes,
        @Nullable XDebuggerTreeNodeHyperlink link
    ) {
        synchronized (myChildren) {
            done();
        }
    }

    @Override
    public boolean isObsolete() {
        return myResult.isDone();
    }

    private void done() {
        myResult.complete(List.copyOf(myChildren));
    }
}
