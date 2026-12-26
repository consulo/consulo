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
package consulo.ide.impl.idea.openapi.project.impl;

import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.application.options.pathMacros.PathMacroListEditor;
import consulo.localize.LocalizeValue;
import consulo.project.localize.ProjectLocalize;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import org.jspecify.annotations.Nullable;

import java.util.Collection;

/**
 * @author Eugene Zhuravlev
 * @since 2004-12-04
 */
public class UndefinedMacrosConfigurable implements Configurable {
    private final LocalizeValue myText;
    private final Collection<String> myUndefinedMacroNames;

    private @Nullable PathMacroListEditor myEditor;

    public UndefinedMacrosConfigurable(LocalizeValue text, Collection<String> undefinedMacroNames) {
        myText = text;
        myUndefinedMacroNames = undefinedMacroNames;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return ProjectLocalize.projectConfigurePathVariablesTitle();
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        // important: do not allow to remove or change macro name for already defined macros before project is loaded
        PathMacroListEditor editor = new PathMacroListEditor(myUndefinedMacroNames);
        myEditor = editor;

        DockLayout root = DockLayout.create(Space.LARGE);
        root.top(HtmlLabel.create(myText.map(text -> text.replace("\n", "<br>"))));
        root.center(editor.getComponent());
        return root;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        PathMacroListEditor editor = myEditor;
        return editor != null && editor.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        PathMacroListEditor editor = myEditor;
        if (editor != null) {
            editor.commit();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        PathMacroListEditor editor = myEditor;
        if (editor != null) {
            editor.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myEditor = null;
    }
}
