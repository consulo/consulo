// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.change.diff.lst;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.diff.DiffContext;
import consulo.diff.DiffTool;
import consulo.diff.DiffToolType;
import consulo.diff.FrameDiffTool;
import consulo.diff.impl.internal.fragment.UnifiedDiffTool;
import consulo.diff.impl.internal.viewer.simple.SimpleDiffTool;
import consulo.diff.internal.DiffToolSubstitutor;
import consulo.diff.request.DiffRequest;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.versionControlSystem.lineStatus.PartialLocalLineStatusTracker;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

public final class LocalChangeListDiffTool {
    public static final Key<Boolean> ALLOW_EXCLUDE_FROM_COMMIT = Key.create("Diff.LocalChangeListDiffTool.ALLOW_EXCLUDE_FROM_COMMIT");

    private LocalChangeListDiffTool() {
    }

    @ExtensionImpl
    public static class Simple extends Base {
        @Inject
        public Simple(Application application) {
            super(application, SimpleDiffTool.class);
        }

        @Override
        @RequiredUIAccess
        protected FrameDiffTool.DiffViewer createComponent(DiffContext context, DiffRequest request) {
            return new SimpleLocalChangeListDiffViewer(context, (LocalChangeListDiffRequest) request);
        }
    }

    @ExtensionImpl
    public static class Unified extends Base {
        @Inject
        public Unified(Application application) {
            super(application, UnifiedDiffTool.class);
        }

        @Override
        @RequiredUIAccess
        protected FrameDiffTool.DiffViewer createComponent(DiffContext context, DiffRequest request) {
            return new UnifiedLocalChangeListDiffViewer(context, (LocalChangeListDiffRequest) request);
        }

        @Override
        protected DiffToolType getToolType() {
            return DiffToolType.UNIFIED;
        }
    }

    private abstract static class Base implements DiffToolSubstitutor {
        private final Application myApplication;
        private final Class<? extends FrameDiffTool> myReplacementClass;
        private final FrameDiffTool myTool = new MyTool();

        protected Base(Application application, Class<? extends FrameDiffTool> replacementClass) {
            myApplication = application;
            myReplacementClass = replacementClass;
        }

        public boolean canShow(DiffContext context, DiffRequest request) {
            if (!(request instanceof LocalChangeListDiffRequest localRequest)) {
                return false;
            }
            return localRequest.getLineStatusTracker() instanceof PartialLocalLineStatusTracker;
        }

        public String getName() {
            return myApplication.getExtensionPoint(DiffTool.class).findExtensionOrFail(myReplacementClass).getName();
        }

        @RequiredUIAccess
        protected abstract FrameDiffTool.DiffViewer createComponent(DiffContext context, DiffRequest request);

        protected DiffToolType getToolType() {
            return DiffToolType.DEFAULT;
        }

        @Override
        public @Nullable DiffTool getReplacement(DiffTool tool, DiffContext context, DiffRequest request) {
            if (!myReplacementClass.isInstance(tool)) {
                return null;
            }
            if (!canShow(context, request)) {
                return null;
            }
            return myTool;
        }

        private class MyTool implements FrameDiffTool {
            @Override
            public String getName() {
                return Base.this.getName();
            }

            @Override
            public boolean canShow(DiffContext context, DiffRequest request) {
                return Base.this.canShow(context, request);
            }

            @Override
            @RequiredUIAccess
            public DiffViewer createComponent(DiffContext context, DiffRequest request) {
                return Base.this.createComponent(context, request);
            }

            @Override
            public DiffToolType getToolType() {
                return Base.this.getToolType();
            }
        }
    }
}
