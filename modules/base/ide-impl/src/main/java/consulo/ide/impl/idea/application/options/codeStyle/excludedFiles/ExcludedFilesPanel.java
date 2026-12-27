// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.application.options.codeStyle.excludedFiles;

import consulo.application.localize.ApplicationLocalize;
import consulo.content.scope.NamedScope;
import consulo.content.scope.NamedScopesHolder;
import consulo.dataContext.DataManager;
import consulo.ide.impl.idea.ide.util.scopeChooser.ScopeChooserConfigurable;
import consulo.ide.localize.IdeLocalize;
import consulo.ide.setting.ShowSettingsUtil;
import consulo.language.codeStyle.fileSet.FileSetDescriptor;
import consulo.language.codeStyle.fileSet.NamedScopeDescriptor;
import consulo.language.codeStyle.ui.setting.CodeStyleSchemesModel;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.Component;
import consulo.ui.Length;
import consulo.ui.ListBox;
import consulo.ui.PseudoComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The scopes whose files are not formatted.
 */
public class ExcludedFilesPanel implements PseudoComponent {
    /**
     * Keeps the scope which was selected when the dialog closes.
     */
    private static class ScopePicker extends ScopeChooserConfigurable {
        private @Nullable NamedScope myPickedScope;

        private ScopePicker(Project project) {
            super(project);
        }

        @Override
        @RequiredUIAccess
        public void disposeUIResources() {
            NamedScope scope = getSelectedScope();
            if (scope != null) {
                myPickedScope = scope;
            }
            super.disposeUIResources();
        }
    }

    /**
     * Of the list with its toolbar, in heights of the font. It does not depend on the rows, so the fields below stay where they are.
     */
    private static final int HEIGHT = 10;

    private final CodeStyleSchemesModel mySchemesModel;
    private final Consumer<List<FileSetDescriptor>> myOnChange;

    private final MutableFlatDataModel<FileSetDescriptor> myDescriptors = FlatDataModel.of(List.of());
    private final ListBox<FileSetDescriptor> myListBox = ListBox.create(myDescriptors);
    private final Component myComponent;

    /**
     * @param onChange gets the descriptors after the user has changed them
     */
    @RequiredUIAccess
    public ExcludedFilesPanel(CodeStyleSchemesModel schemesModel, Consumer<List<FileSetDescriptor>> onChange) {
        mySchemesModel = schemesModel;
        myOnChange = onChange;

        myListBox.setPlaceholder(UILocalize.messageNothingtoshow());
        myListBox.setRenderer((presentation, item) -> {
            FileSetDescriptor descriptor = item.getValue();
            if (descriptor == null) {
                return;
            }
            if (descriptor instanceof NamedScopeDescriptor) {
                presentation.withIcon(PlatformIconGroup.ideLocalscope());
            }
            String name = descriptor.getName();
            presentation.append(name != null ? name : String.valueOf(descriptor.getPattern()));
        });

        Component decorated = ToolbarDecoratorBuilderFactory.getInstance()
            .create(myListBox)
            .addOrReplaceAction(new AddAction<FileSetDescriptor>() {
                @Override
                @RequiredUIAccess
                protected void doAdd(AnActionEvent e) {
                    addDescriptor(e);
                }
            })
            .addOrReplaceAction(new RemoveAction<FileSetDescriptor>() {
                @Override
                @RequiredUIAccess
                protected void doRemove(FileSetDescriptor descriptor, AnActionEvent e) {
                    List<FileSetDescriptor> descriptors = getDescriptors();
                    descriptors.remove(descriptor);
                    changeDescriptors(descriptors, null);
                }
            })
            .addOrReplaceAction(new EditAction<FileSetDescriptor>() {
                @Override
                @RequiredUIAccess
                protected void doEdit(FileSetDescriptor descriptor, AnActionEvent e) {
                    if (descriptor instanceof NamedScopeDescriptor scopeDescriptor) {
                        ensureScopeExists(scopeDescriptor);
                        editScopes(scopeDescriptor);
                    }
                    else {
                        editScopes(null);
                    }
                }
            })
            .disableAction(UpMoveAction.class)
            .disableAction(DownMoveAction.class)
            .build();

        DockLayout layout = DockLayout.create();
        layout.center(decorated);
        layout.setHeight(Length.ofFont(HEIGHT));
        myComponent = layout;
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myComponent;
    }

    @RequiredUIAccess
    public void setDescriptors(List<FileSetDescriptor> descriptors) {
        myDescriptors.replaceAll(new ArrayList<>(descriptors));
    }

    private List<FileSetDescriptor> getDescriptors() {
        List<FileSetDescriptor> descriptors = new ArrayList<>();
        for (int i = 0; i < myDescriptors.getSize(); i++) {
            descriptors.add(myDescriptors.get(i));
        }
        return descriptors;
    }

    @RequiredUIAccess
    private void changeDescriptors(List<FileSetDescriptor> descriptors, @Nullable FileSetDescriptor toSelect) {
        setDescriptors(descriptors);
        myListBox.setValue(toSelect);
        myOnChange.accept(descriptors);
    }

    @RequiredUIAccess
    private void addDescriptor(AnActionEvent e) {
        List<NamedScope> scopes = getAvailableScopes();
        if (scopes.isEmpty()) {
            editScopes(null);
            return;
        }

        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        for (NamedScope scope : scopes) {
            group.add(DumbAwareAction.create(scope.getPresentableName(), event -> addScope(scope)));
        }
        group.addSeparator();
        group.add(DumbAwareAction.create(ApplicationLocalize.buttonEditScopes(), event -> editScopes(null)));

        JBPopupFactory.getInstance()
            .createActionGroupPopup(
                IdeLocalize.addScopePopupTitle().get(),
                group.build(),
                DataManager.getInstance().getDataContext(myListBox),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            )
            .showUnderneathOf(e);
    }

    /**
     * Adds the scope below the selected one, or selects it if it is there already.
     */
    @RequiredUIAccess
    private void addScope(NamedScope scope) {
        List<FileSetDescriptor> descriptors = getDescriptors();
        for (FileSetDescriptor descriptor : descriptors) {
            if (scope.getScopeId().equals(descriptor.getName())) {
                myListBox.setValue(descriptor);
                return;
            }
        }

        FileSetDescriptor added = new NamedScopeDescriptor(scope);
        FileSetDescriptor selected = myListBox.getValue();
        int index = selected == null ? -1 : descriptors.indexOf(selected);
        descriptors.add(index < 0 ? descriptors.size() : index + 1, added);
        changeDescriptors(descriptors, added);
    }

    /**
     * @param edited is replaced by the scope which is selected in the end, {@code null} to add that scope
     */
    @RequiredUIAccess
    private void editScopes(@Nullable NamedScopeDescriptor edited) {
        ScopePicker picker = new ScopePicker(getScopesProject());
        ShowSettingsUtil.getInstance()
            .editConfigurable(myListBox, picker, () -> {
                if (edited != null) {
                    picker.selectScope(edited.getName());
                }
            })
            .thenRun(() -> {
                NamedScope scope = picker.myPickedScope;
                if (scope == null) {
                    return;
                }
                if (edited == null) {
                    //noinspection RequiredXAction
                    addScope(scope);
                }
                else {
                    //noinspection RequiredXAction
                    replaceScope(edited, scope);
                }
            });
    }

    @RequiredUIAccess
    private void replaceScope(NamedScopeDescriptor edited, NamedScope scope) {
        List<FileSetDescriptor> descriptors = getDescriptors();
        int index = descriptors.indexOf(edited);
        if (index < 0) {
            return;
        }

        NamedScopeDescriptor replacement = new NamedScopeDescriptor(scope);
        boolean sameName = replacement.getName().equals(edited.getName());
        if (!sameName && getUsedNames().contains(replacement.getName())) {
            // the other scope is in the list already
            return;
        }
        descriptors.set(index, replacement);
        changeDescriptors(descriptors, replacement);
    }

    private List<NamedScope> getAvailableScopes() {
        Set<String> usedNames = getUsedNames();
        List<NamedScope> scopes = new ArrayList<>();
        for (NamedScopesHolder holder : getScopeHolders()) {
            for (NamedScope scope : holder.getEditableScopes()) {
                if (!usedNames.contains(scope.getScopeId())) {
                    scopes.add(scope);
                }
            }
        }
        return scopes;
    }

    private Set<String> getUsedNames() {
        Set<String> names = new HashSet<>();
        for (FileSetDescriptor descriptor : getDescriptors()) {
            if (descriptor instanceof NamedScopeDescriptor) {
                names.add(descriptor.getName());
            }
        }
        return names;
    }

    /**
     * The settings may come from another project, which has scopes this one has not.
     */
    private void ensureScopeExists(NamedScopeDescriptor descriptor) {
        for (NamedScopesHolder holder : getScopeHolders()) {
            if (holder.getScope(descriptor.getName()) != null) {
                return;
            }
        }
        NamedScopesHolder holder = DependencyValidationManager.getInstance(getScopesProject());
        holder.addScope(holder.createScope(descriptor.getName(), descriptor.getFileSet()));
    }

    /**
     * A scheme of the application has the scopes every new project gets.
     */
    private Project getScopesProject() {
        return mySchemesModel.isProjectScheme(mySchemesModel.getSelectedScheme())
            ? mySchemesModel.getProject()
            : ProjectManager.getInstance().getDefaultProject();
    }

    private List<NamedScopesHolder> getScopeHolders() {
        Project project = getScopesProject();
        return List.of(DependencyValidationManager.getInstance(project), NamedScopeManager.getInstance(project));
    }
}
