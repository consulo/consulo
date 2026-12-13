// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.diff.internal;

import consulo.diff.content.DiffContent;
import consulo.logging.Logger;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.ControlFlowException;

import java.util.List;

/**
 * Hady helper to implement the {@link consulo.diff.request.DiffRequest#onAssigned} and {@link DiffContent#onAssigned}
 */
public class AssignmentTracker {
    private static final Logger LOG = Logger.getInstance(AssignmentTracker.class);

    public static void onContentsAssigned(List<DiffContent> contents, boolean isAssigned) {
        try {
            for (DiffContent content : contents) {
                content.onAssigned(isAssigned);
            }
        }
        catch (Throwable e) {
            LOG.error(wrapControlFlow(e));
        }
    }

    private int myAssignments = 0;

    @RequiredUIAccess
    public final void onAssigned(boolean isAssigned) {
        if (isAssigned) {
            myAssignments++;
        }
        else {
            myAssignments--;
        }
        LOG.assertTrue(myAssignments >= 0);

        try {
            if (isAssigned) {
                if (myAssignments == 1) {
                    onFirstAssignment();
                }

                onEachAssignment();
            }
            else {
                onEachUnassignment();

                if (myAssignments == 0) {
                    onLastUnassignment();
                }
            }
        }
        catch (Throwable e) {
            LOG.error(wrapControlFlow(e));
        }
    }

    @RequiredUIAccess
    public void onEachAssignment() {
    }

    @RequiredUIAccess
    public void onEachUnassignment() {
    }

    @RequiredUIAccess
    public void onFirstAssignment() {
    }

    @RequiredUIAccess
    public void onLastUnassignment() {
    }

    private static Throwable wrapControlFlow(Throwable e) {
        return e instanceof ControlFlowException ? new RuntimeException(e) : e;
    }
}
