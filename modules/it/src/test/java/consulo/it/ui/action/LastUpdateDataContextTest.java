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
package consulo.it.ui.action;

import consulo.application.Application;
import consulo.dataContext.DataContext;
import consulo.dataContext.DataContextWrapper;
import consulo.dataContext.DataManager;
import consulo.dataContext.UiDataProvider;
import consulo.it.HeadlessApplicationExtension;
import consulo.localize.LocalizeValue;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.impl.internal.action.ActionRunnerAsync;
import consulo.ui.layout.VerticalLayout;
import consulo.util.dataholder.Key;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An action is updated once more before it is performed. The update runs in the background, but it has to see the data which only the ui
 * thread has, like the selection of a tree: else the action is taken for a disabled one, and nothing happens on a click.
 *
 * @author VISTALL
 * @since 2026-12-30
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class LastUpdateDataContextTest {
    private static final Key<String> SELECTION = Key.create("LastUpdateDataContextTest.selection");
    private static final Key<String> ADDED = Key.create("LastUpdateDataContextTest.added");

    private static class DataAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private final Key<String> myKey;

        private DataAction(Key<String> key) {
            super(LocalizeValue.of("Test"));
            myKey = key;
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(e.getData(myKey) != null);
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
        }
    }

    @Test
    public void dataOfUIThreadIsSeen(Application application) throws Exception {
        assertThat(isEnabled(application, SELECTION, "selected")).isTrue();
    }

    @Test
    public void actionWithoutDataIsDisabled(Application application) throws Exception {
        assertThat(isEnabled(application, SELECTION, null)).isFalse();
    }

    /**
     * What a caller adds to the context of a component is not lost.
     */
    @Test
    public void dataOfCallerIsSeen(Application application) throws Exception {
        assertThat(isEnabled(application, ADDED, null)).isTrue();
    }

    private static boolean isEnabled(Application application, Key<String> key, @Nullable String selection) throws Exception {
        CompletableFuture<Boolean> result = application.getLastUIAccess().<CompletableFuture<Boolean>>giveAsync(() -> {
            VerticalLayout component = VerticalLayout.create();
            component.putUserData(UiDataProvider.KEY, sink -> sink.set(SELECTION, UIAccess.isUIThread() ? selection : null));

            DataContext context = new DataContextWrapper(DataManager.getInstance().getDataContext(component)) {
                @Override
                public <T> @Nullable T getData(Key<T> dataId) {
                    return dataId == ADDED ? cast("added") : super.getData(dataId);
                }
            };

            DataAction action = new DataAction(key);
            AnActionEvent event = AnActionEvent.createFromAnAction(action, null, "Test", context);
            return ActionRunnerAsync.lastUpdateAndCheckDumbAsync(action, event, false);
        }).get(60, TimeUnit.SECONDS);
        return result.get(60, TimeUnit.SECONDS);
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }
}
