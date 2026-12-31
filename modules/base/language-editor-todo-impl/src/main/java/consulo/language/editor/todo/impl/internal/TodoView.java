// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.todo.impl.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ApplicationManager;
import consulo.application.ui.util.TodoPanelSettings;
import consulo.component.messagebus.MessageBusConnection;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.editor.todo.TodoConfiguration;
import consulo.language.editor.todo.TodoConfigurationListener;
import consulo.language.editor.todo.impl.internal.localize.LanguageTodoLocalize;
import consulo.language.editor.todo.impl.internal.node.TodoTreeBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.project.ui.wm.ToolWindowManager;
import consulo.project.ui.wm.ToolWindowManagerListener;
import consulo.ui.ModalityState;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.content.Content;
import consulo.ui.ex.content.ContentFactory;
import consulo.ui.ex.content.ContentManager;
import consulo.ui.ex.content.event.ContentManagerEvent;
import consulo.ui.ex.content.event.ContentManagerListener;
import consulo.ui.ex.toolWindow.ToolWindow;
import consulo.util.lang.StringUtil;
import consulo.util.xml.serializer.annotation.Attribute;
import consulo.util.xml.serializer.annotation.OptionTag;
import consulo.versionControlSystem.PluginVcsMappingListener;
import consulo.versionControlSystem.ProjectLevelVcsManager;
import consulo.versionControlSystem.VcsListener;
import consulo.versionControlSystem.VcsMappingListener;
import consulo.versionControlSystem.change.ChangeListManager;
import consulo.virtualFileSystem.fileType.FileTypeEvent;
import consulo.virtualFileSystem.fileType.FileTypeListener;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.jspecify.annotations.Nullable;
import java.util.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Singleton
@State(name = "TodoView", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
@ServiceAPI(ComponentScope.PROJECT)
@ServiceImpl
public class TodoView implements PersistentStateComponent<TodoView.State>, Disposable {
    private final Project myProject;

    private @Nullable ToolWindow myToolWindow;
    private @Nullable ContentManager myContentManager;
    private final Map<Content, TodoPanel> myPanels = new LinkedHashMap<>();
    private final List<Content> myNotAddedContent = new ArrayList<>();

    private State state = new State();

    private @Nullable Content myChangeListTodosContent;

    private final MyVcsListener myVcsListener = new MyVcsListener();

    @Inject
    public TodoView(Project project) {
        myProject = project;

        state.all.arePackagesShown = true;
        state.all.isAutoScrollToSource = true;

        state.current.isAutoScrollToSource = true;

        state.changeList.arePackagesShown = true;
        state.changeList.isAutoScrollToSource = true;

        MessageBusConnection connection = project.getMessageBus().connect(this);
        connection.subscribe(TodoConfigurationListener.class, new MyTodoConfigurationListener());
        connection.subscribe(FileTypeListener.class, new MyFileTypeListener());
        connection.subscribe(VcsMappingListener.class, myVcsListener);
        connection.subscribe(PluginVcsMappingListener.class, myVcsListener);
    }

    static class State {
        @Attribute(value = "selected-index")
        public int selectedIndex;

        @OptionTag(value = "selected-file", nameAttribute = "id", tag = "todo-panel", valueAttribute = "")
        public TodoPanelSettings current = new TodoPanelSettings();

        @OptionTag(value = "all", nameAttribute = "id", tag = "todo-panel", valueAttribute = "")
        public TodoPanelSettings all = new TodoPanelSettings();

        @OptionTag(value = "default-changelist", nameAttribute = "id", tag = "todo-panel", valueAttribute = "")
        public TodoPanelSettings changeList = new TodoPanelSettings();

        @OptionTag(value = "scope", nameAttribute = "id", tag = "todo-panel", valueAttribute = "")
        public TodoPanelSettings scope = new TodoPanelSettings();

        State() {
            // not in the states which were saved before it had settings of its own
            scope.arePackagesShown = true;
            scope.isAutoScrollToSource = true;
        }
    }

    @Override
    public void loadState(State state) {
        this.state = state;
    }

    @Override
    public State getState() {
        if (myContentManager != null) {
            // all panel were constructed
            Content content = myContentManager.getSelectedContent();
            state.selectedIndex = content == null ? -1 : myContentManager.getIndexOfContent(content);
        }
        return state;
    }

    @Override
    public void dispose() {
    }

    @RequiredUIAccess
    public void initToolWindow(ToolWindow toolWindow) {
        // Create panels
        Content allTodosContent = createContent(LanguageTodoLocalize.titleProject());
        TodoPanel allTodos = addPanel(
            allTodosContent,
            new TodoPanel(myProject, state.all, false, allTodosContent, new AllTodosTreeBuilder(myProject))
        );

        ActionGroup gearActions = ActionGroup.newImmutableBuilder()
            .text(LanguageTodoLocalize.groupViewOptions())
            .setPopup()
            .add(allTodos.createAutoScrollToSourceAction())
            .addSeparator()
            .addAll(TodoPanel.createGroupByActionGroup())
            .build();
        toolWindow.setAdditionalGearActions(gearActions);

        Content currentFileTodosContent = createContent(LanguageTodoLocalize.titleTodoCurrentFile());
        addPanel(currentFileTodosContent, new CurrentFileTodosPanel(myProject, state.current, currentFileTodosContent));

        String tabName = getTabNameForChangeList(ChangeListManager.getInstance(myProject).getDefaultChangeList().getName());
        Content changeListTodosContent = createContent(LocalizeValue.of(tabName));
        myChangeListTodosContent = changeListTodosContent;
        addPanel(
            changeListTodosContent,
            new ChangeListTodosPanel(myProject, state.changeList, changeListTodosContent, new ChangeListTodosTreeBuilder(myProject))
        );

        Content scopeBasedTodoContent = createContent(LanguageTodoLocalize.titleTodoScopeBased());
        addPanel(scopeBasedTodoContent, new ScopeBasedTodosPanel(myProject, state.scope, scopeBasedTodoContent));

        myToolWindow = toolWindow;
        ContentManager contentManager = toolWindow.getContentManager();
        myContentManager = contentManager;

        contentManager.addContent(allTodosContent);
        contentManager.addContent(currentFileTodosContent);
        contentManager.addContent(scopeBasedTodoContent);

        if (ProjectLevelVcsManager.getInstance(myProject).hasActiveVcss()) {
            myVcsListener.myIsVisible = true;
            contentManager.addContent(changeListTodosContent);
        }
        for (Content content : myNotAddedContent) {
            contentManager.addContent(content);
        }
        myNotAddedContent.clear();

        Content content = contentManager.getContent(state.selectedIndex);
        contentManager.setSelectedContent(content == null ? allTodosContent : content);

        contentManager.addContentManagerListener(new ContentManagerListener() {
            @Override
            public void selectionChanged(ContentManagerEvent event) {
                updateVisiblePanels();
            }
        });
        myProject.getMessageBus().connect(this).subscribe(ToolWindowManagerListener.class, new ToolWindowManagerListener() {
            @Override
            public void stateChanged(ToolWindowManager toolWindowManager) {
                myProject.getUIAccess().giveIfNeed(TodoView.this::updateVisiblePanels);
            }
        });
        updateVisiblePanels();
    }

    private static Content createContent(LocalizeValue name) {
        Content content = ContentFactory.getInstance().createUIContent(null, name.get(), false);
        content.setCloseable(false);
        return content;
    }

    private TodoPanel addPanel(Content content, TodoPanel panel) {
        content.setUIComponent(panel.getUIComponent());
        Disposer.register(this, panel);
        myPanels.put(content, panel);
        return panel;
    }

    /**
     * Only the panel which is seen searches for the items.
     */
    @RequiredUIAccess
    private void updateVisiblePanels() {
        ToolWindow toolWindow = myToolWindow;
        ContentManager contentManager = myContentManager;
        if (toolWindow == null || contentManager == null || myProject.isDisposed() || toolWindow.isDisposed()) {
            return;
        }
        Content selected = toolWindow.isVisible() ? contentManager.getSelectedContent() : null;
        myPanels.forEach((content, panel) -> panel.setUpdatable(content == selected));
    }

    
    static String getTabNameForChangeList(String changelistName) {
        changelistName = changelistName.trim();
        String suffix = "Changelist";
        return StringUtil.endsWithIgnoreCase(changelistName, suffix) ? changelistName : changelistName + " " + suffix;
    }

    private final class MyVcsListener implements VcsListener {
        private boolean myIsVisible;

        @Override
        public void directoryMappingChanged() {
            ApplicationManager.getApplication().invokeLater(() -> {
                if (myContentManager == null || myProject.isDisposed()) {
                    // was not initialized yet
                    return;
                }

                boolean hasActiveVcss = ProjectLevelVcsManager.getInstance(myProject).hasActiveVcss();
                if (myIsVisible && !hasActiveVcss) {
                    myContentManager.removeContent(myChangeListTodosContent, false);
                    myIsVisible = false;
                }
                else if (!myIsVisible && hasActiveVcss) {
                    myContentManager.addContent(myChangeListTodosContent);
                    myIsVisible = true;
                }
            }, ModalityState.nonModal());
        }
    }

    private final class MyTodoConfigurationListener implements TodoConfigurationListener {
        @Override
        public void propertyChanged(String propertyName, Object oldValue, Object newValue) {
            if (TodoConfiguration.PROP_TODO_PATTERNS.equals(propertyName) || TodoConfiguration.PROP_TODO_FILTERS.equals(propertyName)) {
                updateFilters();
            }
            else if (TodoConfiguration.PROP_MULTILINE.equals(propertyName)) {
                myProject.getUIAccess().giveIfNeed(() -> {
                    for (TodoPanel panel : myPanels.values()) {
                        panel.rebuildCache();
                    }
                });
            }
        }

        private void updateFilters() {
            myProject.getUIAccess().giveIfNeed(() -> {
                for (TodoPanel panel : myPanels.values()) {
                    panel.updateTodoFilter();
                }
            });
        }
    }

    private final class MyFileTypeListener implements FileTypeListener {
        @Override
        public void fileTypesChanged(FileTypeEvent e) {
            refresh();
        }
    }

    public void refresh() {
        myProject.getUIAccess().giveIfNeed(() -> {
            for (TodoPanel panel : myPanels.values()) {
                panel.getTreeBuilder().rebuildCache();
            }
        });
    }

    @RequiredUIAccess
    public void addCustomTodoView(TodoTreeBuilderFactory factory, String title, TodoPanelSettings settings) {
        Content content = ContentFactory.getInstance().createUIContent(null, title, true);
        content.setCloseable(true);
        TodoPanel panel = addPanel(content, new ChangeListTodosPanel(myProject, settings, content, factory.createTreeBuilder(myProject)));
        content.setDisposer(() -> {
            myPanels.remove(content);
            Disposer.dispose(panel);
        });

        if (myContentManager == null) {
            myNotAddedContent.add(content);
        }
        else {
            myContentManager.addContent(content);
        }
    }
}
