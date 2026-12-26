/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.copyright.impl.internal.ui;

import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.disposer.Disposable;
import consulo.language.copyright.UpdateCopyrightsProvider;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.language.copyright.ui.TemplateCommentPanel;
import consulo.language.file.FileTypeManager;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.fileType.FileType;

import java.util.ArrayList;
import java.util.List;

/**
 * @author anna
 * @since 2008-12-04
 */
public class CopyrightFormattingConfigurable extends SearchableConfigurable.Parent.Abstract implements Configurable.NoScroll {
    private final Project myProject;
    private final TemplateCommentPanel myPanel;

    CopyrightFormattingConfigurable(Project project) {
        myProject = project;
        myPanel = new TemplateCommentPanel(project);
    }

    @Override
    public String getId() {
        return "template.copyright.formatting";
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LanguageCopyrightLocalize.configurableCopyrightformattingconfigurableDisplayName();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        return myPanel.createUIComponent(parentDisposable);
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return myPanel.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        myPanel.apply();
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        myPanel.reset();
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myPanel.disposeUIResources();
        for (Configurable configurable : getConfigurables()) {
            configurable.disposeUIResources();
        }
    }

    @Override
    public boolean hasOwnContent() {
        return true;
    }

    @Override
    protected Configurable[] buildConfigurables() {
        List<Configurable> list = new ArrayList<>();
        for (FileType fileType : FileTypeManager.getInstance().getRegisteredFileTypes()) {
            UpdateCopyrightsProvider<?> provider = UpdateCopyrightsProvider.forFileType(fileType);
            if (provider != null) {
                list.add(provider.createConfigurable(myProject, myPanel, fileType));
            }
        }
        list.sort(DISPLAY_NAME_COMPARATOR);
        return list.toArray(Configurable[]::new);
    }
}
