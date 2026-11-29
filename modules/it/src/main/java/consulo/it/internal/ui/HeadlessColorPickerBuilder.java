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
package consulo.it.internal.ui;

import consulo.headless.ui.impl.HeadlessColorPickerBuilderBase;
import consulo.it.HeadlessAnswers;
import consulo.it.internal.HeadlessUIAccess;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.color.ColorValue;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * A colour picker answered by its id from {@link HeadlessAnswers}.
 *
 * @author VISTALL
 * @since 2026-10-03
 */
public class HeadlessColorPickerBuilder extends HeadlessColorPickerBuilderBase {
    @Override
    @RequiredUIAccess
    public CompletableFuture<ColorValue> showAsync(@Nullable Window parent) {
        HeadlessAnswers answers = HeadlessUIAccess.INSTANCE.getAnswers();
        HeadlessAnswers.ValueAnswer answer = answers == null ? null : answers.colorPickerAnswer(myId);
        if (answer == null) {
            return CompletableFuture.failedFuture(HeadlessAnswers.unexpected(answers, "color picker", myId, getTitle()));
        }

        Object value = answer.value();
        if (value == null) {
            return CompletableFuture.completedFuture(null);
        }
        if (!(value instanceof ColorValue color)) {
            return CompletableFuture.failedFuture(new IllegalStateException("color picker answered with " + value));
        }

        Consumer<ColorValue> consumer = myColorChangedConsumer;
        if (consumer != null) {
            consumer.accept(color);
        }
        return CompletableFuture.completedFuture(color);
    }
}
