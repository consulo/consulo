// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.template.event;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.TopicAPI;
import consulo.language.editor.template.TemplateState;
import consulo.ui.annotation.RequiredUIAccess;

/**
 * A template started in an editor of the project.
 */
@TopicAPI(ComponentScope.PROJECT)
public interface TemplateManagerListener {
    @RequiredUIAccess
    void templateStarted(TemplateState state);
}
