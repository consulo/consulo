/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.remoteServer;

import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.util.FormBuilder;

public abstract class RemoteServerConfigurable implements UnnamedConfigurable {
    /**
     * When user edits a server configuration IDEA periodically tries to connect to the server to check the configuration and show
     * the connection status. If it isn't desirable (e.g. if required credentials aren't specified yet) return {@code false} from this method.
     *
     * @return {@code true} if it makes sense to check connection to the remote server
     */
    public boolean canCheckConnection() {
        return true;
    }

    /**
     * Adds the settings of the server to the form, which has the name of the server in its first row.
     */
    @RequiredUIAccess
    public abstract void fillForm(FormBuilder form, Disposable parentDisposable);

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        FormBuilder form = FormBuilder.create();
        fillForm(form, parentDisposable);
        return form.build();
    }
}
