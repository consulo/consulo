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
package consulo.fileEditor.event;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicAPI;
import consulo.navigation.OpenFileDescriptor;

/**
 * An editor was opened at a place for the user to look at - a navigation which requested the focus, as going to a
 * declaration or picking a target of a gutter icon does. A frontend which shows its editors elsewhere follows it there.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@TopicAPI(ComponentScope.PROJECT)
public interface FileEditorNavigationListener {
    void navigated(OpenFileDescriptor descriptor);
}
