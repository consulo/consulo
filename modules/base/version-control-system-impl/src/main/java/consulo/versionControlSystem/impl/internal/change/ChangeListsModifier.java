// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change;

import consulo.logging.Logger;
import consulo.versionControlSystem.change.Change;
import consulo.versionControlSystem.change.LocalChangeList;
import consulo.versionControlSystem.impl.internal.change.local.AddList;
import consulo.versionControlSystem.impl.internal.change.local.ChangeListCommand;
import consulo.versionControlSystem.impl.internal.change.local.EditComment;
import consulo.versionControlSystem.impl.internal.change.local.EditData;
import consulo.versionControlSystem.impl.internal.change.local.EditName;
import consulo.versionControlSystem.impl.internal.change.local.MoveChanges;
import consulo.versionControlSystem.impl.internal.change.local.RemoveList;
import consulo.versionControlSystem.impl.internal.change.local.SetDefault;
import consulo.versionControlSystem.impl.internal.change.local.SetReadOnly;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Either applies change lists modification directly to the passed {@code mainWorker}
 * or queues the modifications if update is in progress {@code isInsideUpdate} and applies them to the updated worker {@code finishUpdate}
 * <p>
 * NB: synchronization aspect is external for this class; only logic here
 */
public class ChangeListsModifier {
    private static final Logger LOG = Logger.getInstance(ChangeListsModifier.class);

    private final ChangeListWorker.Main myWorker;
    private volatile boolean myInsideUpdate;
    private final List<ChangeListCommand> myCommandQueue;
    private final DelayedNotificator myNotificator;

    public ChangeListsModifier(ChangeListWorker.Main mainWorker, DelayedNotificator notificator) {
        myWorker = mainWorker;
        myNotificator = notificator;
        myCommandQueue = new ArrayList<>();
    }

    public LocalChangeList addChangeList(String name, @Nullable String comment, @Nullable Object data) {
        AddList command = new AddList(name, comment, data);
        impl(command);
        LocalChangeList newList = command.getNewListCopy();
        return newList != null ? newList : myWorker.getDefaultList();
    }

    public void setDefault(String name, boolean automatic) {
        SetDefault command = new SetDefault(name, automatic);
        impl(command);
    }

    public void removeChangeList(String name) {
        RemoveList command = new RemoveList(name);
        impl(command);
    }

    public void moveChangesTo(String name, List<? extends Change> changes) {
        MoveChanges command = new MoveChanges(name, changes);
        impl(command);
    }

    public boolean setReadOnly(String name, boolean value) {
        SetReadOnly command = new SetReadOnly(name, value);
        impl(command);
        return command.isResult();
    }

    public boolean editName(String fromName, String toName) {
        EditName command = new EditName(fromName, toName);
        impl(command);
        return command.isResult();
    }

    public @Nullable String editComment(String fromName, String newComment) {
        EditComment command = new EditComment(fromName, newComment);
        impl(command);
        return command.getOldComment();
    }

    public boolean editData(String fromName, @Nullable Object newData) {
        EditData command = new EditData(fromName, newData);
        impl(command);
        return command.isResult();
    }

    private void impl(ChangeListCommand command) {
        if (!myWorker.areChangeListsEnabled()) {
            LOG.warn("Changelists are disabled, command ignored", new Throwable());
            return;
        }
        if (myInsideUpdate) {
            // apply command and store it to be applied again when update is finished
            // notification about this invocation might be sent later if the update is cancelled
            command.apply(myWorker);
            myCommandQueue.add(command);
        }
        else {
            // apply and notify immediately
            command.apply(myWorker);
            myNotificator.callNotify(command);
        }
    }

    public boolean isInsideUpdate() {
        return myInsideUpdate;
    }

    public void enterUpdate() {
        myInsideUpdate = true;
    }

    public void finishUpdate(ChangeListWorker.@Nullable ForUpdate updateWorker) {
        myInsideUpdate = false;

        if (!myWorker.areChangeListsEnabled()) {
            if (!myCommandQueue.isEmpty()) {
                LOG.warn("Changelists are disabled, commands ignored: " + myCommandQueue);
            }
            myCommandQueue.clear();
            return;
        }

        if (updateWorker != null) {
            for (ChangeListCommand command : myCommandQueue) {
                command.apply(updateWorker);
            }
        }

        for (ChangeListCommand command : myCommandQueue) {
            myNotificator.callNotify(command);
        }
        myCommandQueue.clear();
    }
}
