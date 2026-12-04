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
package consulo.lsp.server.impl.internal.protocol;

import consulo.lsp.server.protocol.Range;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code CallHierarchyIncomingCall} ({@code from}) and {@code CallHierarchyOutgoingCall} ({@code to}) of the protocol:
 * the other end of the call, and where the calls are in the caller.
 *
 * @author VISTALL
 * @since 2026-12-04
 */
public final class HierarchyCall {
    public @Nullable HierarchyItem from;
    public @Nullable HierarchyItem to;
    public List<Range> fromRanges = new ArrayList<>();
}
