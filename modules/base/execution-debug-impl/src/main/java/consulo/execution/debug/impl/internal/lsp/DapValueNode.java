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

import consulo.execution.debug.frame.XFullValueEvaluator;
import consulo.execution.debug.frame.XValue;
import consulo.execution.debug.frame.XValueNode;
import consulo.execution.debug.frame.presentation.XValuePresentation;
import consulo.execution.debug.ui.XValuePresentationUtil;
import consulo.execution.debug.ui.XValueTree;
import consulo.localize.LocalizeValue;
import consulo.ui.image.Image;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * Collects how a value is presented: its text, its type, and whether it has children.
 *
 * @author VISTALL
 * @since 2026-12-01
 */
final class DapValueNode implements XValueNode {
    record Presentation(String value, @Nullable String type, boolean hasChildren) {
    }

    final CompletableFuture<Presentation> myResult = new CompletableFuture<>();
    private final String myName;
    private final XValue myValue;

    DapValueNode(String name, XValue value) {
        myName = name;
        myValue = value;
    }

    @Override
    public void setPresentation(@Nullable Image icon, @Nullable String type, String value, boolean hasChildren) {
        myResult.complete(new Presentation(value, type, hasChildren));
    }

    @Override
    public void setPresentation(@Nullable Image icon, XValuePresentation presentation, boolean hasChildren) {
        myResult.complete(new Presentation(XValuePresentationUtil.computeValueText(presentation), presentation.getType(), hasChildren));
    }

    @Override
    public void setPresentation(
        @Nullable Image icon,
        @Nullable String type,
        String separator,
        @Nullable String value,
        boolean hasChildren
    ) {
        myResult.complete(new Presentation(value == null ? "" : value, type, hasChildren));
    }

    @Override
    public void setFullValueEvaluator(XFullValueEvaluator fullValueEvaluator) {
    }

    @Override
    public LocalizeValue getName() {
        return LocalizeValue.of(myName);
    }

    @Override
    public @Nullable XValue getValueContainer() {
        return myValue;
    }

    @Override
    public @Nullable XValueTree getTree() {
        return null;
    }

    @Override
    public boolean isObsolete() {
        return myResult.isDone();
    }
}
