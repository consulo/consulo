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
package consulo.it.internal;

import consulo.headless.ui.impl.HeadlessUIAccessBase;
import consulo.it.HeadlessAnswers;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The single UI thread of headless integration tests, and the place the answers of the running test are installed.
 *
 * @author VISTALL
 */
public final class HeadlessUIAccess extends HeadlessUIAccessBase {
    public static final HeadlessUIAccess INSTANCE = new HeadlessUIAccess();

    private final AtomicReference<@Nullable HeadlessAnswers> myAnswers = new AtomicReference<>();

    private HeadlessUIAccess() {
        super("Headless UI Thread");
    }

    public void installAnswers(HeadlessAnswers answers) {
        if (!myAnswers.compareAndSet(null, answers)) {
            throw new IllegalStateException("headless answers are already installed");
        }
    }

    public void removeAnswers(HeadlessAnswers answers) {
        myAnswers.compareAndSet(answers, null);
    }

    public @Nullable HeadlessAnswers getAnswers() {
        return myAnswers.get();
    }
}
