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

package consulo.ide.impl.idea.ide.util.scopeChooser;

import consulo.configurable.MasterDetailsConfigurable;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.localize.CommonLocalize;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;

/**
 * Details of one scope. The edits go to the draft at once, which the list of the scopes applies.
 *
 * @author anna
 * @since 2006-07-01
 */
class ScopeConfigurable implements MasterDetailsConfigurable<ScopeDraft> {
    private final Project myProject;
    private final ScopeDraft myDraft;
    private final Function<ScopeDraft, NamedScopesHolder> myHolderProvider;
    private final Runnable myUpdateTree;

    private @Nullable TextBox myNameBox;
    private @Nullable Component myComponent;

    ScopeConfigurable(
        Project project,
        ScopeDraft draft,
        Function<ScopeDraft, NamedScopesHolder> holderProvider,
        Runnable updateTree
    ) {
        myProject = project;
        myDraft = draft;
        myHolderProvider = holderProvider;
        myUpdateTree = updateTree;
    }

    @Override
    public ScopeDraft getEditableObject() {
        return myDraft;
    }

    @Override
    public Image getIcon() {
        return myHolderProvider.apply(myDraft).getIcon();
    }

    @Override
    public LocalizeValue getDisplayName() {
        return LocalizeValue.of(myDraft.getName());
    }

    @Override
    public LocalizeValue getBannerSlogan() {
        return IdeLocalize.scopeBannerText(myDraft.getName());
    }

    @RequiredUIAccess
    @Override
    public void updateName() {
        TextBox nameBox = myNameBox;
        if (nameBox != null) {
            nameBox.setValue(myDraft.getName(), false);
        }
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        Component component = myComponent;
        if (component != null) {
            return component;
        }

        TextBox nameBox = TextBox.create(myDraft.getName());
        nameBox.addValueListener(event -> {
            myDraft.setName(StringUtil.notNullize(event.getValue()));
            myUpdateTree.run();
        });
        myNameBox = nameBox;

        ScopeEditorPanel panel = new ScopeEditorPanel(myProject, myHolderProvider.apply(myDraft), parentDisposable);
        panel.setScope(myDraft.getPackageSet());
        panel.setScopeListener(scope -> {
            myDraft.setPackageSet(scope);
            myUpdateTree.run();
        });

        CheckBox sharedBox = CheckBox.create(IdeLocalize.shareScopeCheckboxTitle(), myDraft.isShared());
        sharedBox.addValueListener(event -> {
            myDraft.setShared(sharedBox.getValueOrError());
            panel.setHolder(myHolderProvider.apply(myDraft));
            myUpdateTree.run();
        });

        DockLayout root = DockLayout.create(Space.LARGE);
        root.center(panel.createComponent(FormBuilder.create().addLabeled(CommonLocalize.nameLabelText(), nameBox)));
        root.bottom(sharedBox);
        myComponent = root;
        return root;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        return false;
    }

    @RequiredUIAccess
    @Override
    public void apply() {
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myNameBox = null;
        myComponent = null;
    }
}
