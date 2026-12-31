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
package consulo.it.disposer;

import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.it.HeadlessApplicationExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A background read expires with its project, and may be started while the project is being closed.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class DisposerTryRegisterTest {
    @Test
    public void parentWhichIsBeingDisposedTakesNoChildren() {
        Disposable parent = Disposable.newDisposable("parent");
        List<Boolean> registered = new ArrayList<>();
        Disposer.register(parent, () -> registered.add(Disposer.tryRegister(parent, Disposable.newDisposable("late child"))));

        Disposer.dispose(parent);
        registered.add(Disposer.tryRegister(parent, Disposable.newDisposable("child of a disposed parent")));

        assertThat(registered).containsExactly(false, false);
    }
}
