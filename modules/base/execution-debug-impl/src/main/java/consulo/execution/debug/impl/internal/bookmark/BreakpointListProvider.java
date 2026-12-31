// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.execution.debug.impl.internal.bookmark;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.util.DebouncedUpdates;
import consulo.application.ReadAction;
import consulo.bookmark.BookmarksListProvider;
import consulo.bookmark.event.BookmarksListener;
import consulo.execution.debug.XDebuggerManager;
import consulo.execution.debug.breakpoint.ui.XBreakpointGroup;
import consulo.execution.debug.breakpoint.ui.XBreakpointGroupingRule;
import consulo.execution.debug.icon.ExecutionDebugIconGroup;
import consulo.execution.debug.impl.internal.action.handler.XDebuggerEditBreakpointActionHandler;
import consulo.execution.debug.impl.internal.breakpoint.XBreakpointManagerImpl;
import consulo.execution.debug.impl.internal.breakpoint.XBreakpointUtil;
import consulo.execution.debug.impl.internal.action.handler.XBreakpointsDialogState;
import consulo.execution.debug.impl.internal.breakpoint.ui.BreakpointItem;
import consulo.execution.debug.impl.internal.breakpoint.ui.BreakpointPanelProvider;
import consulo.execution.debug.localize.XDebuggerLocalize;
import consulo.localize.LocalizeValue;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.platform.base.localize.ActionLocalize;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.AbstractTreeNodeCache;
import consulo.ui.Component;
import consulo.ui.Point2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.tree.PresentationData;
import consulo.ui.style.ComponentColors;
import consulo.util.concurrent.coroutine.Coroutine;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@ExtensionImpl
public class BreakpointListProvider implements BookmarksListProvider {
    private record GroupKey(XBreakpointGroup group, Object parentKey) {
    }

    private static final int UPDATE_DELAY = 50;

    private final Project myProject;
    private @Nullable RootNode myRoot;

    @Inject
    public BreakpointListProvider(Project project) {
        myProject = project;
    }

    @Override
    public int getWeight() {
        return 200;
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    @RequiredReadAction
    public synchronized @Nullable AbstractTreeNode<?> createNode() {
        if (myRoot == null) {
            myRoot = new RootNode(myProject, XBreakpointUtil.collectPanelProviders());
        }
        return myRoot.hasVisibleBreakpoints() ? myRoot : null;
    }

    @Override
    public LocalizeValue getEditActionText() {
        return ActionLocalize.actionEditbreakpointText();
    }

    @Override
    public boolean canEdit(Object selection) {
        return selection instanceof ItemNode;
    }

    @Override
    @RequiredUIAccess
    public void performEdit(Object selection, Component parent) {
        if (selection instanceof ItemNode node) {
            XDebuggerEditBreakpointActionHandler.INSTANCE.editBreakpoint(myProject, parent, new Point2D(0, 0), node.getValue());
        }
    }

    @Override
    public LocalizeValue getDeleteActionText() {
        return XDebuggerLocalize.xdebuggerRemoveLineBreakpointActionText();
    }

    @Override
    public boolean canDelete(List<?> selection) {
        return !selection.isEmpty() && selection.stream().allMatch(ItemNode.class::isInstance);
    }

    @Override
    @RequiredUIAccess
    public void performDelete(List<?> selection, Component parent) {
        for (Object it : selection) {
            if (it instanceof ItemNode node) {
                node.getValue().removed(myProject);
            }
        }
    }

    private static class RootNode extends AbstractTreeNode<LocalizeValue> implements Comparator<Object> {
        private Map<Object, Object> myMap = Map.of();
        private final AbstractTreeNodeCache<Object, AbstractTreeNode<?>> myCache;
        private final List<BreakpointPanelProvider> myProviders;
        private final DebouncedUpdates<Object> myUpdates;

        private RootNode(Project project, List<BreakpointPanelProvider> providers) {
            super(project, XDebuggerLocalize.xbreakpointsDialogTitle());
            myProviders = providers;
            myCache = new AbstractTreeNodeCache<>(this, it -> createNode(project, it));
            myUpdates = new DebouncedUpdates<>(project, "bookmarks-breakpoints", UPDATE_DELAY, true, ignored -> updateBreakpoints());
            for (BreakpointPanelProvider provider : providers) {
                provider.addListener(breakpoint -> scheduleUpdate(), project, project);
            }
            scheduleUpdate();
        }

        private synchronized boolean hasVisibleBreakpoints() {
            return myMap.containsValue(getValue());
        }

        private synchronized List<Object> getKeys(Object value) {
            List<Object> keys = new ArrayList<>();
            for (Map.Entry<Object, Object> entry : myMap.entrySet()) {
                if (entry.getValue().equals(value)) {
                    keys.add(entry.getKey());
                }
            }
            keys.sort(this);
            return keys;
        }

        @Override
        public int compare(Object o1, Object o2) {
            if (o1 instanceof BreakpointItem item1 && o2 instanceof BreakpointItem item2) {
                boolean default1 = item1.isDefaultBreakpoint();
                boolean default2 = item2.isDefaultBreakpoint();
                return default1 != default2 ? default1 ? -1 : 1 : item1.compareTo(item2);
            }
            if (o1 instanceof GroupKey key1 && o2 instanceof GroupKey key2) {
                return key1.group().compareTo(key2.group());
            }
            return o1 instanceof GroupKey ? -1 : 1;
        }

        @Override
        @RequiredReadAction
        public Collection<AbstractTreeNode> getChildren() {
            return new ArrayList<>(myCache.getNodes(getKeys(getValue())));
        }

        @Override
        protected void update(PresentationData presentation) {
            presentation.setIcon(ExecutionDebugIconGroup.breakpointBreakpoint());
            presentation.setPresentableText(getValue());
        }

        private void scheduleUpdate() {
            myUpdates.queue(this);
        }

        @SuppressWarnings("unchecked")
        private void updateBreakpoints() {
            if (myProject.isDisposed()) {
                return;
            }
            Map<Object, Object> breakpoints = ReadAction.compute(() -> {
                List<BreakpointItem> items = new ArrayList<>();
                List<XBreakpointGroupingRule> rules = new ArrayList<>();
                for (BreakpointPanelProvider provider : myProviders) {
                    provider.provideBreakpointItems(myProject, items);
                    provider.createBreakpointsGroupingRules(rules);
                }
                XBreakpointsDialogState settings =
                    ((XBreakpointManagerImpl) XDebuggerManager.getInstance(myProject).getBreakpointManager()).getBreakpointsDialogSettings();
                Set<XBreakpointGroupingRule> enabledRules = new TreeSet<>(XBreakpointGroupingRule.PRIORITY_COMPARATOR);
                for (XBreakpointGroupingRule rule : rules) {
                    if (rule.isAlwaysEnabled() || settings != null && settings.getSelectedGroupingRules().contains(rule.getId())) {
                        enabledRules.add(rule);
                    }
                }

                Map<Object, Object> result = new HashMap<>();
                for (BreakpointItem item : items) {
                    if (item.calcNavigateOptions().canNavigate()) {
                        Object parentKey = getValue(); // root
                        for (XBreakpointGroupingRule rule : enabledRules) { // descending priority: outermost groups first
                            XBreakpointGroup group = rule.getGroup(item.getBreakpoint(), List.of());
                            if (group != null) {
                                GroupKey groupKey = new GroupKey(group, parentKey);
                                result.put(groupKey, parentKey);
                                parentKey = groupKey;
                            }
                        }
                        result.put(item, parentKey);
                    }
                }
                return result;
            });
            synchronized (this) {
                myMap = breakpoints;
            }
            if (!myProject.isDisposed()) {
                myProject.getMessageBus().syncPublisher(BookmarksListener.class).structureChanged(this);
            }
        }
    }

    private static @Nullable AbstractTreeNode<?> createNode(Project project, Object value) {
        return value instanceof BreakpointItem item
            ? new ItemNode(project, item)
            : value instanceof GroupKey key ? new GroupNode(project, key) : null;
    }

    private static class GroupNode extends AbstractTreeNode<GroupKey> {
        private final AbstractTreeNodeCache<Object, AbstractTreeNode<?>> myCache;

        private GroupNode(Project project, GroupKey value) {
            super(project, value);
            myCache = new AbstractTreeNodeCache<>(this, it -> createNode(project, it));
        }

        private List<Object> getKeys() {
            for (Object node = getParent(); node instanceof AbstractTreeNode<?> treeNode; node = treeNode.getParent()) {
                if (node instanceof RootNode rootNode) {
                    return rootNode.getKeys(getValue());
                }
            }
            return List.of();
        }

        @Override
        @RequiredReadAction
        public Collection<AbstractTreeNode> getChildren() {
            return new ArrayList<>(myCache.getNodes(getKeys()));
        }

        @Override
        protected void update(PresentationData presentation) {
            presentation.setIcon(getValue().group().getIcon(true));
            presentation.setPresentableText(getValue().group().getName());
        }
    }

    private static class ItemNode extends AbstractTreeNode<BreakpointItem> {
        private ItemNode(Project project, BreakpointItem item) {
            super(project, item);
        }

        @Override
        @RequiredReadAction
        public NavigateOptions calcNavigateOptions() {
            return getValue().calcNavigateOptions();
        }

        @Override
        public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
            return getValue().navigateAsync();
        }

        @Override
        @RequiredReadAction
        public Collection<AbstractTreeNode> getChildren() {
            return List.of();
        }

        @Override
        protected void update(PresentationData presentation) {
            presentation.setIcon(getValue().getIcon());
            presentation.setPresentableText(getValue().getDisplayText());
            if (!getValue().isEnabled()) {
                presentation.setForcedTextForeground(ComponentColors.DISABLED_TEXT);
            }
        }
    }
}
