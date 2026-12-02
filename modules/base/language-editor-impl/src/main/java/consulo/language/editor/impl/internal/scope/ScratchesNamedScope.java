// Copyright 2000-2017 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.scope;

import consulo.language.editor.scope.localize.AnalysisScopeLocalize;
import consulo.content.scope.AbstractPackageSet;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.language.scratch.RootType;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

public class ScratchesNamedScope extends NamedScope {
    public static final String ID = "Scratches and Consoles";

    public ScratchesNamedScope() {
        super(ID, AnalysisScopeLocalize.scratchesAndConsoles(), PlatformIconGroup.scopeScratches(), new AbstractPackageSet(AnalysisScopeLocalize.scratchesAndConsoles().get()) {
            @Override
            public boolean contains(VirtualFile file, Project project, @Nullable NamedScopesHolder holder) {
                return ScratchesNamedScope.contains(project, file);
            }
        });
    }

    public static boolean contains(Project project, VirtualFile file) {
        RootType rootType = RootType.forFile(file);
        return rootType != null && !(rootType.isHidden() || rootType.isIgnored(project, file));
    }
}
