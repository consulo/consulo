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

import consulo.execution.debug.evaluation.XDebuggerEvaluator;
import consulo.execution.debug.frame.XValue;
import consulo.localize.LocalizeValue;

import java.util.concurrent.CompletableFuture;

/**
 * Receives the value an expression evaluates to, or why it does not.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
final class DapEvaluationCallback implements XDebuggerEvaluator.XEvaluationCallback {
    final CompletableFuture<XValue> myResult = new CompletableFuture<>();

    @Override
    public void evaluated(XValue result) {
        myResult.complete(result);
    }

    @Override
    public void errorOccurred(LocalizeValue errorMessage) {
        myResult.completeExceptionally(new IllegalStateException(errorMessage.get()));
    }
}
