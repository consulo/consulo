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
package consulo.lsp.ui.impl.internal;

import consulo.ui.Component;
import consulo.ui.DialogCancelledException;
import consulo.ui.InputBoxBuilder;
import consulo.ui.Window;
import consulo.ui.impl.BaseInputBoxBuilder;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * The protocol has no standard way to ask the user for a value, so until the client side handles such a request the
 * box answers as cancelled.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public class LspInputBoxBuilder<V, C extends Component> extends BaseInputBoxBuilder<V, C> {
    @Override
    public InputBoxBuilder<V, C> id(String id) {
        return this;
    }

    @Override
    public CompletableFuture<V> showAsync(@Nullable Window owner) {
        return CompletableFuture.failedFuture(new DialogCancelledException());
    }
}
