// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.editor.impl.internal.structureView;

import consulo.navigation.NavigationRunner;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ApplicationPropertiesComponent;
import consulo.application.util.matcher.MinusculeMatcher;
import consulo.application.util.matcher.NameUtil;
import consulo.dataContext.DataManager;
import consulo.dataContext.DataSink;
import consulo.dataContext.UiDataProvider;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.TextEditor;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.fileEditor.internal.FileEditorManagerEx;
import consulo.fileEditor.structureView.StructureView;
import consulo.fileEditor.structureView.StructureViewBuilder;
import consulo.fileEditor.structureView.StructureViewFactory;
import consulo.fileEditor.structureView.StructureViewModel;
import consulo.fileEditor.structureView.TreeBasedStructureViewBuilder;
import consulo.fileEditor.structureView.event.ModelListener;
import consulo.fileEditor.structureView.tree.*;
import consulo.fileEditor.util.FileEditorUtil;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.LangDataKeys;
import consulo.language.editor.PlatformDataKeys;
import consulo.language.editor.localize.LanguageEditorLocalize;
import consulo.language.editor.refactoring.ui.CopyPasteDelegator;
import consulo.language.editor.structureView.StructureViewComposite;
import consulo.language.editor.structureView.StructureViewCompositeModel;
import consulo.language.localize.LanguageLocalize;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ui.view.tree.AbstractTreeNode;
import consulo.project.ui.view.tree.smartTree.TreeStructureUtil;
import consulo.ui.Button;
import consulo.ui.ButtonStyle;
import consulo.ui.CheckBox;
import consulo.ui.Size2D;
import consulo.ui.Tree;
import consulo.ui.TreeNode;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.ClickEvent;
import consulo.ui.event.TreeSelectEvent;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.ex.CopyProvider;
import consulo.ui.ex.PlaceHolder;
import consulo.ui.ex.TreeExpander;
import consulo.ui.ex.action.*;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.ex.popup.JBPopup;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.ex.popup.PopupUpdateProcessorBase;
import consulo.ui.ex.popup.event.JBPopupListener;
import consulo.ui.ex.popup.event.LightweightWindowEvent;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.util.TextWithMnemonic;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The structure of a file in a popup. Typing narrows it down to what matches, and turns on what is not shown - as the inherited
 * members - when nothing does.
 *
 * @author Konstantin Bulenkov
 */
public class FileStructurePopup implements Disposable, UiDataProvider {
    private static final Logger LOG = Logger.getInstance(FileStructurePopup.class);

    private static final String NARROW_DOWN_PROPERTY_KEY = "FileStructurePopup.narrowDown";
    private static final String DIMENSION_SERVICE_KEY = "StructurePopup";
    private static final Size2D SIZE = new Size2D(540, 500);
    private static final int SEARCH_DELAY_MILLIS = 200;

    private final Project myProject;
    private final FileEditor myFileEditor;
    private final StructureViewModel myTreeModel;
    private final TreeStructureActionsOwner myTreeActionsOwner;

    private final StructureViewTree myStructureTree;
    private final Tree<AbstractTreeNode> myTree;
    private final CopyPasteDelegator myCopyPasteDelegator;
    private final @Nullable Object myInitialElement;

    private final Map<TreeAction, CheckBox> myCheckBoxes = new LinkedHashMap<>();
    // turned on because nothing matched the text, and off again once the text is shorter than that
    private final List<Pair<String, CheckBox>> myTriggeredCheckBoxes = new ArrayList<>();
    private boolean myTriggering;

    private @Nullable JBPopup myPopup;
    private String myTitle = "";
    private String mySearchText = "";
    private boolean myCanClose = true;
    private boolean myDisposed;

    @RequiredUIAccess
    public static @Nullable FileStructurePopup create(Project project, FileEditor fileEditor) {
        PsiDocumentManager.getInstance(project).commitAllDocuments();
        StructureViewBuilder builder = fileEditor.getStructureViewBuilder();
        if (builder == null) {
            return null;
        }
        StructureView structureView;
        StructureViewModel treeModel;
        if (builder instanceof TreeBasedStructureViewBuilder treeBasedStructureViewBuilder) {
            structureView = null;
            treeModel = treeBasedStructureViewBuilder.createStructureViewModel(FileEditorUtil.getEditorEx(fileEditor));
        }
        else {
            structureView = builder.createStructureView(StructureViewFactory.getInstance(project), fileEditor, project);
            treeModel = createStructureViewModel(project, fileEditor, structureView);
        }
        if (treeModel instanceof PlaceHolder placeHolder) {
            //noinspection unchecked
            placeHolder.setPlace(TreeStructureUtil.PLACE);
        }
        FileStructurePopup popup = new FileStructurePopup(project, fileEditor, treeModel);
        if (structureView != null) {
            Disposer.register(popup, structureView);
        }
        return popup;
    }

    @RequiredReadAction
    private static StructureViewModel createStructureViewModel(Project project, FileEditor fileEditor, StructureView structureView) {
        StructureViewModel treeModel;
        VirtualFile virtualFile = fileEditor.getFile();
        if (structureView instanceof StructureViewComposite structureViewComposite && virtualFile != null) {
            StructureViewComposite.StructureViewDescriptor[] views = structureViewComposite.getStructureViews();
            PsiFile psiFile = Objects.requireNonNull(PsiManager.getInstance(project).findFile(virtualFile));
            treeModel = new StructureViewCompositeModel(psiFile, FileEditorUtil.getEditorEx(fileEditor), Arrays.asList(views));
            Disposer.register(structureViewComposite, treeModel);
        }
        else {
            treeModel = structureView.getTreeModel();
        }
        return treeModel;
    }

    @RequiredUIAccess
    public FileStructurePopup(Project project, FileEditor fileEditor, StructureViewModel treeModel) {
        myProject = project;
        myFileEditor = fileEditor;
        myTreeModel = treeModel;

        //Stop code analyzer to speedup EDT
        DaemonCodeAnalyzer.getInstance(myProject).disableUpdateByTimer(this);

        myTreeActionsOwner = new TreeStructureActionsOwner(myTreeModel);
        myTreeActionsOwner.setActionIncluded(Sorter.ALPHA_SORTER, true);
        TreeModelWrapper modelWrapper = new TreeModelWrapper(myTreeModel, myTreeActionsOwner);
        Disposer.register(this, modelWrapper);

        myStructureTree = new StructureViewTree(project, myTreeModel, modelWrapper, false, node -> navigateSelectedElement());
        Disposer.register(this, myStructureTree);
        myTree = myStructureTree.getTree();
        myCopyPasteDelegator = new CopyPasteDelegator(myProject, myTree);

        ModelListener modelListener = () -> getUIAccess().giveIfNeed(this::rebuild);
        myTreeModel.addModelListener(modelListener);
        Disposer.register(this, () -> myTreeModel.removeModelListener(modelListener));

        myInitialElement = myTreeModel.getCurrentEditorElement();
    }

    private UIAccess getUIAccess() {
        return myProject.getUIAccess();
    }

    public void setTitle(String title) {
        myTitle = title;
    }

    public Tree<AbstractTreeNode> getTree() {
        return myTree;
    }

    @RequiredUIAccess
    public void show() {
        JBPopup popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(createCenterPanel(), myTree)
            .setTitle(myTitle)
            .setResizable(true)
            .setModalContext(false)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(true)
            .setBelongsToGlobalPopupStack(true)
            .setCancelOnOtherWindowOpen(true)
            .setCancelKeyEnabled(false)
            .setDimensionServiceKey(null, DIMENSION_SERVICE_KEY, true)
            .setCancelCallback(() -> myCanClose)
            .createPopup();
        myPopup = popup;
        Disposer.register(popup, this);

        popup.showCenteredInCurrentWindow(myProject);

        expand()
            .thenComposeAsync(ignored -> selectElement(myInitialElement), getUIAccess())
            .whenCompleteAsync((ignored, error) -> {
                if (error != null) {
                    LOG.warn("The structure was not shown", error);
                }
                myTree.addSelectListener(this::nodeSelected);
                followSearchText();
            }, getUIAccess());
    }

    @RequiredUIAccess
    private DockLayout createCenterPanel() {
        HorizontalLayout checkBoxes = HorizontalLayout.create();
        for (Filter filter : myTreeModel.getFilters()) {
            if (filter instanceof FileStructureFilter fileStructureFilter) {
                addCheckBox(checkBoxes, filter, fileStructureFilter.getCheckBoxText(), fileStructureFilter::getShortcut);
            }
        }
        if (myTreeModel instanceof ProvidingTreeModel providingTreeModel) {
            for (NodeProvider provider : providingTreeModel.getNodeProviders()) {
                if (provider instanceof FileStructureNodeProvider<?> nodeProvider) {
                    addCheckBox(checkBoxes, provider, nodeProvider.getCheckBoxText(), nodeProvider::getShortcut);
                }
            }
        }

        DockLayout topPanel = DockLayout.create();
        topPanel.left(checkBoxes);
        topPanel.right(createSettingsButton());

        DockLayout panel = DockLayout.create();
        panel.top(topPanel);
        panel.center(ScrollableLayout.create(myTree));
        panel.setSize(SIZE);
        panel.putUserData(UiDataProvider.KEY, this);

        Shortcut[] editSource = ActionManager.getInstance().getAction(IdeActions.ACTION_EDIT_SOURCE).getShortcutSet().getShortcuts();
        Shortcut[] enter = CustomShortcutSet.fromString("ENTER").getShortcuts();
        DumbAwareAction.create(e -> navigateSelectedElement())
            .registerCustomShortcutSet(new CustomShortcutSet(ArrayUtil.mergeArrays(editSource, enter)), myTree, this);
        DumbAwareAction.create(e -> {
            // the first one ends the search
            if (StringUtil.isEmpty(mySearchText) && StringUtil.isEmpty(myTree.getSpeedSearchText())) {
                cancel();
            }
        }).registerCustomShortcutSet(CustomShortcutSet.fromString("ESCAPE"), myTree, this);
        return panel;
    }

    // region what is shown

    @RequiredUIAccess
    private void addCheckBox(HorizontalLayout panel, TreeAction action, @Nullable String text, Supplier<Shortcut[]> ownShortcuts) {
        if (text == null) {
            // nothing to turn it off with
            myTreeActionsOwner.setActionIncluded(action, action instanceof Filter);
            return;
        }

        Shortcut[] shortcuts = action instanceof ActionShortcutProvider provider
            ? KeymapUtil.getActiveKeymapShortcuts(provider.getActionIdForShortcut()).getShortcuts()
            : ownShortcuts.get();

        String plainText = TextWithMnemonic.parse(text.trim()).getText();
        String label = StringUtil.capitalize(StringUtil.trimStart(plainText, "Show "));
        if (shortcuts.length > 0) {
            label += " (" + KeymapUtil.getShortcutText(shortcuts[0]) + ")";
        }

        boolean selected = getDefaultValue(action);
        boolean reverted = action instanceof Filter filter && filter.isReverted();
        myTreeActionsOwner.setActionIncluded(action, reverted != selected);

        CheckBox checkBox = CheckBox.create(LocalizeValue.of(label), selected);
        checkBox.setFocusable(false);
        checkBox.addValueListener(event -> {
            boolean state = checkBox.getValue();
            if (!myTriggering) {
                saveState(action, state);
            }
            myTreeActionsOwner.setActionIncluded(action, reverted != state);
            rebuild();
        });
        if (shortcuts.length > 0) {
            DumbAwareAction.create(e -> checkBox.setValue(!checkBox.getValue()))
                .registerCustomShortcutSet(new CustomShortcutSet(shortcuts), myTree, this);
        }

        panel.add(checkBox);
        myCheckBoxes.put(action, checkBox);
    }

    @RequiredUIAccess
    private Button createSettingsButton() {
        Button settingsButton = Button.create(LocalizeValue.empty());
        settingsButton.setIcon(PlatformIconGroup.generalGearplain());
        settingsButton.addStyle(ButtonStyle.TOOLBAR);
        settingsButton.setFocusable(false);

        List<AnAction> sorters = new ArrayList<>();
        for (Sorter sorter : myTreeModel.getSorters()) {
            if (sorter.isVisible()) {
                sorters.add(new SorterAction(sorter));
            }
        }
        settingsButton.addClickListener(event -> showSettings(event, sorters));
        return settingsButton;
    }

    @RequiredUIAccess
    private void showSettings(ClickEvent event, List<AnAction> sorters) {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        if (!sorters.isEmpty()) {
            group.addAll(sorters);
            group.addSeparator();
        }
        group.add(new ToggleAction(LanguageEditorLocalize.structurePopupNarrowDown()) {
            @Override
            public boolean isSelected(AnActionEvent e) {
                return isShouldNarrowDown();
            }

            @Override
            @RequiredUIAccess
            public void setSelected(AnActionEvent e, boolean state) {
                ApplicationPropertiesComponent.getInstance().setValue(NARROW_DOWN_PROPERTY_KEY, Boolean.toString(state));
                search();
            }
        });

        ListPopup popup = JBPopupFactory.getInstance().createActionGroupPopup(
            null,
            group.build(),
            DataManager.getInstance().getDataContext(event.getComponent()),
            JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
            false
        );
        popup.addListener(new JBPopupListener() {
            @Override
            public void onClosed(LightweightWindowEvent e) {
                myCanClose = true;
            }
        });
        myCanClose = false;
        popup.showBy(event);
    }

    private static boolean isShouldNarrowDown() {
        return ApplicationPropertiesComponent.getInstance().getBoolean(NARROW_DOWN_PROPERTY_KEY, true);
    }

    private static boolean getDefaultValue(TreeAction action) {
        String propertyName = TreeStructureUtil.getPropertyName(action.getSerializePropertyName());
        return ApplicationPropertiesComponent.getInstance().getBoolean(propertyName, Sorter.ALPHA_SORTER.equals(action));
    }

    private static void saveState(TreeAction action, boolean state) {
        String propertyName = TreeStructureUtil.getPropertyName(action.getSerializePropertyName());
        ApplicationPropertiesComponent.getInstance().setValue(propertyName, state);
    }

    private CompletableFuture<?> expand() {
        return myStructureTree.expandLevels(myTreeModel instanceof StructureViewCompositeModel ? 3 : 2);
    }

    @RequiredUIAccess
    private void rebuild() {
        AbstractTreeNode selected = myStructureTree.getSelectedNode();
        Object element = selected == null ? null : StructureViewNodes.unwrapValue(selected);
        myStructureTree.rebuild()
            .thenComposeAsync(ignored -> expand(), getUIAccess())
            .thenRunAsync(() -> {
                if (mySearchText.isEmpty()) {
                    selectElement(element);
                }
                else {
                    showFound();
                }
            }, getUIAccess());
    }

    // endregion

    // region search

    /**
     * The tree takes what the user types, so it is asked for that regularly.
     */
    private void followSearchText() {
        if (myDisposed) {
            return;
        }
        String text = StringUtil.notNullize(myTree.getSpeedSearchText());
        if (!text.equals(mySearchText)) {
            boolean shorter = text.length() < mySearchText.length();
            mySearchText = text;
            if (!shorter || !turnOffTriggered()) {
                search();
            }
        }
        getUIAccess().getScheduler().schedule(this::followSearchText, SEARCH_DELAY_MILLIS, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void search() {
        Predicate<AbstractTreeNode> filter = mySearchText.isEmpty() || !isShouldNarrowDown() ? null : matching(createMatcher(mySearchText));
        myStructureTree.setFilter(filter).thenRunAsync(this::showFound, getUIAccess());
    }

    @RequiredUIAccess
    private void showFound() {
        if (myDisposed) {
            return;
        }
        if (mySearchText.isEmpty()) {
            expand();
            return;
        }

        TreeNode<AbstractTreeNode> root = myTree.getRootNode();
        if (root == null) {
            return;
        }
        String text = mySearchText;
        root.findChild(node -> true)
            .thenComposeAsync(first -> {
                if (first == null) {
                    turnOnNext(text);
                    return CompletableFuture.completedFuture(null);
                }
                return myTree.expandAll().thenComposeAsync(
                    ignored -> myStructureTree.selectPath(() -> findBest(text), () -> {
                    }),
                    getUIAccess()
                );
            }, getUIAccess());
    }

    private static MinusculeMatcher createMatcher(String text) {
        return NameUtil.buildMatcher("*" + text).withSeparators(" ()").build();
    }

    private static Predicate<AbstractTreeNode> matching(MinusculeMatcher matcher) {
        return node -> {
            String text = StructureViewNodes.getSpeedSearchText(node);
            return text != null && matcher.matches(text);
        };
    }

    /**
     * Nothing was found: shows more, as long as there is more to show.
     */
    @RequiredUIAccess
    private void turnOnNext(String text) {
        for (CheckBox checkBox : myCheckBoxes.values()) {
            if (!checkBox.getValue()) {
                myTriggeredCheckBoxes.add(0, Pair.create(text, checkBox));
                trigger(checkBox);
                return;
            }
        }
    }

    /**
     * @return whether something was turned off, which shows the structure again
     */
    @RequiredUIAccess
    private boolean turnOffTriggered() {
        List<CheckBox> checkBoxes = new ArrayList<>();
        Iterator<Pair<String, CheckBox>> iterator = myTriggeredCheckBoxes.iterator();
        while (iterator.hasNext()) {
            Pair<String, CheckBox> next = iterator.next();
            if (next.getFirst().length() <= mySearchText.length()) {
                break;
            }
            iterator.remove();
            checkBoxes.add(next.getSecond());
        }
        if (checkBoxes.isEmpty()) {
            return false;
        }
        myStructureTree.setFilter(mySearchText.isEmpty() || !isShouldNarrowDown() ? null : matching(createMatcher(mySearchText)));
        checkBoxes.forEach(this::trigger);
        return true;
    }

    @RequiredUIAccess
    private void trigger(CheckBox checkBox) {
        myTriggering = true;
        try {
            checkBox.setValue(!checkBox.getValue());
        }
        finally {
            myTriggering = false;
        }
    }

    /**
     * @return the path to the best match, where one close to what the caret is at goes before a better one elsewhere
     */
    @RequiredReadAction
    private List<AbstractTreeNode> findBest(String text) {
        MinusculeMatcher matcher = createMatcher(text);
        List<List<AbstractTreeNode>> paths = new ArrayList<>(myStructureTree.collectPaths(matching(matcher)));
        if (paths.isEmpty()) {
            return List.of();
        }
        paths.sort(Comparator.comparingInt(path -> -matcher.matchingDegree(getText(path, path.size() - 1))));

        if (myInitialElement instanceof PsiElement initial && initial.isValid()) {
            // children of the initial element, its siblings, then what is deeper in it
            List<AbstractTreeNode> close = find(paths, path -> isElement(path, path.size() - 2, initial));
            PsiElement parent = initial.getParent();
            if (close == null && parent != null) {
                close = find(paths, path -> isElement(path, path.size() - 2, parent));
            }
            if (close == null) {
                close = find(paths, path -> path.stream().anyMatch(node -> initial.equals(StructureViewNodes.unwrapValue(node))));
            }
            if (close != null) {
                return close;
            }
        }
        return paths.get(0);
    }

    private static String getText(List<AbstractTreeNode> path, int index) {
        return StringUtil.notNullize(StructureViewNodes.getSpeedSearchText(path.get(index)));
    }

    private static boolean isElement(List<AbstractTreeNode> path, int index, PsiElement element) {
        return index >= 0 && element.equals(StructureViewNodes.unwrapValue(path.get(index)));
    }

    private static @Nullable List<AbstractTreeNode> find(List<List<AbstractTreeNode>> paths, Predicate<List<AbstractTreeNode>> condition) {
        for (List<AbstractTreeNode> path : paths) {
            if (condition.test(path)) {
                return path;
            }
        }
        return null;
    }

    // endregion

    // region selection

    /**
     * Selects the element, or the first node when it is not there.
     */
    @RequiredUIAccess
    private CompletableFuture<?> selectElement(@Nullable Object element) {
        return myStructureTree.select(() -> element, true, () -> {
        }).thenComposeAsync(selected -> {
            TreeNode<AbstractTreeNode> root = myTree.getRootNode();
            if (selected || root == null || myTree.getSelectedNode() != null) {
                return CompletableFuture.completedFuture(null);
            }
            return root.findChild(node -> true).thenAcceptAsync(first -> {
                if (first != null && !myDisposed) {
                    myTree.select(first);
                }
            }, getUIAccess());
        }, getUIAccess());
    }

    @RequiredUIAccess
    private void nodeSelected(TreeSelectEvent<AbstractTreeNode> event) {
        JBPopup popup = myPopup;
        if (popup == null || popup.isDisposed()) {
            return;
        }
        if (event.getInputDetails() instanceof MouseInputDetails) {
            navigateSelectedElement();
            return;
        }
        PopupUpdateProcessorBase updateProcessor = popup.getUserData(PopupUpdateProcessorBase.class);
        if (updateProcessor != null) {
            updateProcessor.updatePopup(myStructureTree.getSelectedNode());
        }
    }

    @RequiredUIAccess
    private boolean navigateSelectedElement() {
        AbstractTreeNode selectedNode = myStructureTree.getSelectedNode();
        if (selectedNode == null) {
            return false;
        }
        if (Application.get().isInternal() && !mySearchText.isEmpty()) {
            LOG.info("Chosen in file structure popup by prefix '" + mySearchText + "': '" + selectedNode.getName() + "'");
        }

        return CommandProcessor.getInstance().<Boolean>newCommand()
            .project(myProject)
            .name(LanguageLocalize.commandNameNavigate())
            .compute(() -> {
                IdeDocumentHistory.getInstance(myProject).includeCurrentCommandAsNavigation();
                if (!selectedNode.calcNavigateOptions().canNavigateToSource()) {
                    return false;
                }
                cancel();
                NavigationRunner.navigate(myProject, selectedNode, true);
                return true;
            });
    }

    private void cancel() {
        if (myPopup != null) {
            myPopup.cancel();
        }
    }

    // endregion

    @Override
    public void uiDataSnapshot(DataSink sink) {
        List<Object> selected = new ArrayList<>();
        for (AbstractTreeNode node : myStructureTree.getSelectedNodes()) {
            selected.add(StructureViewNodes.unwrapValue(node));
        }

        sink.set(Project.KEY, myProject);
        sink.set(FileEditor.KEY, myFileEditor);
        if (myFileEditor instanceof TextEditor textEditor) {
            sink.set(FileEditorManagerEx.NAVIGATE_IN_EDITOR, textEditor.getEditor());
        }
        List<PsiElement> elements = selected.stream().filter(PsiElement.class::isInstance).map(PsiElement.class::cast).toList();
        sink.lazy(PsiElement.KEY, () -> elements.isEmpty() ? null : elements.get(0));
        sink.lazy(PsiElement.KEY_OF_ARRAY, () -> PsiUtilCore.toPsiElementArray(elements));
        List<Navigatable> navigatables = selected.stream().filter(Navigatable.class::isInstance).map(Navigatable.class::cast).toList();
        sink.set(Navigatable.KEY, navigatables.isEmpty() ? null : navigatables.get(0));
        sink.set(Navigatable.KEY_OF_ARRAY, navigatables.isEmpty() ? null : navigatables.toArray(new Navigatable[0]));
        sink.set(LangDataKeys.POSITION_ADJUSTER_POPUP, myPopup);
        sink.set(CopyProvider.KEY, myCopyPasteDelegator.getCopyProvider());
        sink.set(PlatformDataKeys.TREE_EXPANDER, TreeExpander.of(myTree));
    }

    @Override
    public void dispose() {
        myDisposed = true;
    }

    private class SorterAction extends TreeActionWrapper {
        private final TreeAction myAction;

        private SorterAction(TreeAction action) {
            super(action, myTreeActionsOwner);
            myAction = action;
            myTreeActionsOwner.setActionIncluded(action, getDefaultValue(action));
        }

        @Override
        public void update(AnActionEvent e) {
            super.update(e);
            e.getPresentation().setIcon(null);
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            myTreeActionsOwner.setActionIncluded(myAction, TreeModelWrapper.shouldRevert(myAction) != state);
            saveState(myAction, state);
            rebuild();
        }
    }
}
