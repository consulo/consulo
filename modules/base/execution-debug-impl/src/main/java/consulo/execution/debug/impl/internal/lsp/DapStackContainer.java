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
import consulo.execution.debug.frame.XSuspendContext;
import consulo.localize.LocalizeValue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Collects the execution stacks - the threads - of a suspended debug process.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
final class DapStackContainer implements XSuspendContext.XExecutionStackContainer {
    final CompletableFuture<List<XExecutionStack>> myResult = new CompletableFuture<>();
    private final List<XExecutionStack> myStacks = new ArrayList<>();

    @Override
    public void addExecutionStack(List<? extends XExecutionStack> executionStacks, boolean last) {
        synchronized (myStacks) {
            myStacks.addAll(executionStacks);
            if (last) {
                myResult.complete(List.copyOf(myStacks));
            }
        }
    }

    @Override
    public void errorOccurred(LocalizeValue errorMessage) {
        synchronized (myStacks) {
            myResult.complete(List.copyOf(myStacks));
        }
    }

    @Override
    public boolean isObsolete() {
        return myResult.isDone();
    }
}
