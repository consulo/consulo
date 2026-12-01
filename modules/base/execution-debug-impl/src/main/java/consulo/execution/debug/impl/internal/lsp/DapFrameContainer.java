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

import consulo.execution.debug.frame.XExecutionStack;
import consulo.execution.debug.frame.XStackFrame;
import consulo.localize.LocalizeValue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Collects the frames of a stack, at most {@code limit} of them.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
final class DapFrameContainer implements XExecutionStack.XStackFrameContainer {
    final CompletableFuture<List<XStackFrame>> myResult = new CompletableFuture<>();
    private final List<XStackFrame> myFrames = new ArrayList<>();
    private final int myLimit;

    DapFrameContainer(int limit) {
        myLimit = limit;
    }

    @Override
    public void addStackFrames(List<? extends XStackFrame> stackFrames, boolean last) {
        synchronized (myFrames) {
            myFrames.addAll(stackFrames);
            if (last || myFrames.size() >= myLimit) {
                myResult.complete(List.copyOf(myFrames.subList(0, Math.min(myLimit, myFrames.size()))));
            }
        }
    }

    @Override
    public void errorOccurred(LocalizeValue errorMessage) {
        synchronized (myFrames) {
            myResult.complete(List.copyOf(myFrames));
        }
    }

    @Override
    public boolean isObsolete() {
        return myResult.isDone();
    }
}
