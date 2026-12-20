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
package consulo.it.index;

import consulo.it.HeadlessProjectExtension;
import consulo.it.HeadlessProjects;
import consulo.module.content.PushedFilePropertiesUpdater;
import consulo.project.Project;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A push requested once the project is closed - as the pushing task does when the close cancels it and it queues
 * itself again - is dropped, instead of subscribing to the closed project's message bus.
 *
 * @author VISTALL
 */
@ExtendWith(HeadlessProjectExtension.class)
public class PushAfterProjectCloseTest {
    @Test
    public void pushAfterCloseIsDropped(HeadlessProjects projects) throws Exception {
        Project project = projects.open();
        HeadlessProjects.awaitIdle(project);
        PushedFilePropertiesUpdater updater = PushedFilePropertiesUpdater.getInstance(project);

        projects.close(project);
        assertThat(project.isDisposed()).isTrue();

        updater.pushAll();
    }
}
