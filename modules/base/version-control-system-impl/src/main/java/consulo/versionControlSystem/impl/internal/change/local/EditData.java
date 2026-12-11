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
/**
 * Reverts commits selected in the log by creating new commits which undo their changes.
 *
 * @author VISTALL
 * @since 2026-12-11
 */
package consulo.versionControlSystem.impl.internal.change.local;

import consulo.proxy.EventDispatcher;
import consulo.versionControlSystem.change.ChangeListListener;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.ChangeListWorker;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-11
 */
public class EditData implements ChangeListCommand {
    private final String myName;
    private final @Nullable Object myNewData;
    private boolean myResult;
    private @Nullable LocalChangeList myListCopy;

    public EditData(String name, @Nullable Object newData) {
        myName = name;
        myNewData = newData;
    }

    @Override
    public void apply(ChangeListWorker worker) {
        myResult = worker.editData(myName, myNewData);
        myListCopy = myResult ? worker.getCopyByName(myName) : null;
    }

    @Override
    public void doNotify(EventDispatcher<ChangeListListener> dispatcher) {
        if (myListCopy != null) {
            dispatcher.getMulticaster().changeListChanged(myListCopy);
        }
    }

    public boolean isResult() {
        return myResult;
    }
}
