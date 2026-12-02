// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.externalSystem.autolink;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.project.Project;

@ServiceAPI(ComponentScope.PROJECT)
public interface ExternalSystemUnlinkedProjectSettings {
    static ExternalSystemUnlinkedProjectSettings getInstance(Project project) {
        return project.getInstance(ExternalSystemUnlinkedProjectSettings.class);
    }

    boolean isEnabledAutoLink();

    void setEnabledAutoLink(boolean enabledAutoLink);
}
