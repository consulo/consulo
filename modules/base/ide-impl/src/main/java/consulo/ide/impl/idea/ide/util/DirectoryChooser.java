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
package consulo.ide.impl.idea.ide.util;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationPropertiesComponent;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.disposer.Disposer;
import consulo.ide.impl.idea.ide.util.gotoByName.ChooseByNamePanel;
import consulo.ide.impl.idea.ide.util.gotoByName.ChooseByNamePopupComponent;
import consulo.ide.impl.idea.ide.util.gotoByName.GotoClassModel2;
import consulo.ide.internal.DirectoryChooserDialog;
import consulo.ide.util.DirectoryChooserItem;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.module.content.ProjectRootManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.*;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.ScrollPaneFactory;
import consulo.ui.ex.awt.TabbedPaneWrapper;
import consulo.util.collection.ArrayUtil;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DirectoryChooser extends DialogWrapper implements DirectoryChooserDialog {
    static final String FILTER_NON_EXISTING = "filter_non_existing";
    static final String DEFAULT_SELECTION = "last_directory_selection";
    private final DirectoryChooserView myView;
    private boolean myFilterExisting;
    private PsiDirectory myDefaultSelection;
    private List<DirectoryChooserItem> myItems = new ArrayList<>();
    private PsiElement mySelection;
    private final TabbedPaneWrapper myTabbedPaneWrapper;
    private final ChooseByNamePanel myChooseByNamePanel;

    public DirectoryChooser(Project project) {
        this(project, new DirectoryChooserModuleTreeView(project));
    }

    public DirectoryChooser(Project project, DirectoryChooserView view) {
        super(project, true);
        myView = view;
        ApplicationPropertiesComponent propertiesComponent = ApplicationPropertiesComponent.getInstance();
        myFilterExisting = propertiesComponent.isValueSet(FILTER_NON_EXISTING) && propertiesComponent.isTrueValue(FILTER_NON_EXISTING);
        myTabbedPaneWrapper = new TabbedPaneWrapper(getDisposable());
        myChooseByNamePanel = new ChooseByNamePanel(project, new GotoClassModel2(project) {
            
            @Override
            public String[] getNames(boolean checkBoxState) {
                return super.getNames(false);
            }
        }, "", false, null) {
            @Override
            protected void showTextFieldPanel() {
            }

            @Override
            protected void close(boolean isOk) {
                super.close(isOk);
                if (isOk) {
                    List<Object> elements = getChosenElements();
                    if (elements != null && elements.size() > 0) {
                        myActionListener.elementChosen(elements.get(0));
                    }
                    doOKAction();
                }
                else {
                    doCancelAction();
                }
            }
        };
        Disposer.register(myDisposable, myChooseByNamePanel);
        init();
    }

    @Override
    protected void doOKAction() {
        ApplicationPropertiesComponent.getInstance().setValue(FILTER_NON_EXISTING, String.valueOf(myFilterExisting));
        if (myTabbedPaneWrapper.getSelectedIndex() == 1) {
            setSelection(myChooseByNamePanel.getChosenElement());
        }
        DirectoryChooserItem item = myView.getSelectedItem();
        if (item != null) {
            PsiDirectory directory = item.getDirectory();
            if (directory != null) {
                directory.getProject().getInstance(ProjectPropertiesComponent.class)
                    .setValue(DEFAULT_SELECTION, directory.getVirtualFile().getPath());
            }
        }
        super.doOKAction();
    }

    @Override
    @RequiredUIAccess
    protected JComponent createCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout());

        DefaultActionGroup actionGroup = new DefaultActionGroup();
        actionGroup.add(new FilterExistentAction());
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar(ActionPlaces.UNKNOWN, actionGroup, true);
        toolbar.setTargetComponent(myView.getComponent());
        JComponent toolbarComponent = toolbar.getComponent();
        toolbarComponent.setBorder(null);
        panel.add(toolbarComponent, BorderLayout.NORTH);

        myView.onSelectionChange(this::enableButtons);
        JComponent component = myView.getComponent();
        JScrollPane jScrollPane = ScrollPaneFactory.createScrollPane(component);
        //noinspection HardCodedStringLiteral
        int prototypeWidth =
            component.getFontMetrics(component.getFont()).stringWidth("X:\\1234567890\\1234567890\\com\\company\\system\\subsystem");
        jScrollPane.setPreferredSize(new Dimension(Math.max(300, prototypeWidth), 300));

        installEnterAction(component);
        panel.add(jScrollPane, BorderLayout.CENTER);
        myTabbedPaneWrapper.addTab("Directory Structure", panel);

        myChooseByNamePanel.invoke(
            new ChooseByNamePopupComponent.Callback() {
                @Override
                public void elementChosen(Object element) {
                    setSelection(element);
                }
            },
            IdeaModalityState.stateForComponent(getRootPane()),
            false
        );
        myTabbedPaneWrapper.addTab("Choose By Neighbor Class", myChooseByNamePanel.getPanel());

        return myTabbedPaneWrapper.getComponent();
    }

    private void setSelection(Object element) {
        if (element instanceof PsiElement psiElement) {
            mySelection = psiElement;
        }
    }

    private void installEnterAction(JComponent component) {
        KeyStroke enterKeyStroke = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0);
        InputMap inputMap = component.getInputMap();
        ActionMap actionMap = component.getActionMap();
        Object oldActionKey = inputMap.get(enterKeyStroke);
        final Action oldAction = oldActionKey != null ? actionMap.get(oldActionKey) : null;
        inputMap.put(enterKeyStroke, "clickButton");
        actionMap.put(
            "clickButton",
            new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (isOKActionEnabled()) {
                        doOKAction();
                    }
                    else if (oldAction != null) {
                        oldAction.actionPerformed(e);
                    }
                }
            }
        );
    }

    @Override
    protected String getDimensionServiceKey() {
        return "chooseDestDirectoryDialog";
    }

    private void buildFragments() {
        List<DirectoryChooserItem> items = new ArrayList<>(myView.getItemsSize());
        for (int i = 0; i < myView.getItemsSize(); i++) {
            items.add(myView.getItemByIndex(i));
        }
        DirectoryChooserItem.buildFragmentsOf(items);
    }

    @Override
    @RequiredUIAccess
    public JComponent getPreferredFocusedComponent() {
        return myView.getComponent();
    }

    @Override
    @RequiredReadAction
    public void fillList(PsiDirectory[] directories, @Nullable PsiDirectory defaultSelection, Project project, String postfixToShow) {
        fillList(directories, defaultSelection, project, postfixToShow, null);
    }

    @Override
    @RequiredReadAction
    public void fillList(
        PsiDirectory[] directories,
        @Nullable PsiDirectory defaultSelection,
        Project project,
        Map<PsiDirectory, String> postfixes
    ) {
        fillList(directories, defaultSelection, project, null, postfixes);
    }

    @RequiredReadAction
    private void fillList(
        PsiDirectory[] directories,
        @Nullable PsiDirectory defaultSelection,
        Project project,
        String postfixToShow,
        Map<PsiDirectory, String> postfixes
    ) {
        if (myView.getItemsSize() > 0) {
            myView.clearItems();
        }
        if (defaultSelection == null) {
            defaultSelection = getDefaultSelection(directories, project);
            if (defaultSelection == null && directories.length > 0) {
                defaultSelection = directories[0];
            }
        }
        int selectionIndex = -1;
        for (int i = 0; i < directories.length; i++) {
            PsiDirectory directory = directories[i];
            if (directory.equals(defaultSelection)) {
                selectionIndex = i;
                break;
            }
        }
        if (selectionIndex < 0 && directories.length == 1) {
            selectionIndex = 0;
        }

        if (selectionIndex < 0) {
            // find source root corresponding to defaultSelection
            PsiManager manager = PsiManager.getInstance(project);
            VirtualFile[] sourceRoots = ProjectRootManager.getInstance(project).getContentSourceRoots();
            for (VirtualFile sourceRoot : sourceRoots) {
                if (sourceRoot.isDirectory()) {
                    PsiDirectory directory = manager.findDirectory(sourceRoot);
                    if (directory != null && isParent(defaultSelection, directory)) {
                        defaultSelection = directory;
                        break;
                    }
                }
            }
        }

        int existingIdx = 0;
        for (int i = 0; i < directories.length; i++) {
            PsiDirectory directory = directories[i];
            String postfixForDirectory;
            if (postfixes == null) {
                postfixForDirectory = postfixToShow;
            }
            else {
                postfixForDirectory = postfixes.get(directory);
            }
            DirectoryChooserItem itemWrapper = new DirectoryChooserItem(directory, postfixForDirectory);
            myItems.add(itemWrapper);
            if (myFilterExisting) {
                if (selectionIndex == i) {
                    selectionIndex = -1;
                }
                if (!itemWrapper.isExisting()) {
                    if (isParent(directory, defaultSelection)) {
                        myDefaultSelection = directory;
                    }
                    continue;
                }
            }

            myView.addItem(itemWrapper);
            if (selectionIndex < 0 && isParent(directory, defaultSelection)) {
                selectionIndex = existingIdx;
            }
            existingIdx++;
        }
        buildFragments();
        myView.listFilled();
        if (myView.getItemsSize() > 0) {
            if (selectionIndex != -1) {
                myView.selectItemByIndex(selectionIndex);
            }
            else {
                myView.selectItemByIndex(0);
            }
        }
        else {
            myView.clearSelection();
        }
        enableButtons();
        myView.getComponent().repaint();
    }

    @RequiredReadAction
    static @Nullable PsiDirectory getDefaultSelection(PsiDirectory[] directories, Project project) {
        String defaultSelectionPath = project.getInstance(ProjectPropertiesComponent.class).getValue(DEFAULT_SELECTION);
        if (defaultSelectionPath != null) {
            VirtualFile directoryByDefault = LocalFileSystem.getInstance().findFileByPath(defaultSelectionPath);
            if (directoryByDefault != null) {
                PsiDirectory directory = PsiManager.getInstance(project).findDirectory(directoryByDefault);
                return directory != null && ArrayUtil.find(directories, directory) > -1 ? directory : null;
            }
        }
        return null;
    }

    static boolean isParent(@Nullable PsiDirectory directory, @Nullable PsiDirectory parentCandidate) {
        while (directory != null) {
            if (directory.equals(parentCandidate)) {
                return true;
            }
            directory = directory.getParentDirectory();
        }
        return false;
    }

    private void enableButtons() {
        setOKActionEnabled(myView.getSelectedItem() != null);
    }

    @Override
    public @Nullable PsiDirectory getSelectedDirectory() {
        if (mySelection != null) {
            PsiFile file = mySelection.getContainingFile();
            if (file != null) {
                return file.getContainingDirectory();
            }
        }
        DirectoryChooserItem wrapper = myView.getSelectedItem();
        if (wrapper == null) {
            return null;
        }
        return wrapper.getDirectory();
    }

    private class FilterExistentAction extends ToggleAction {
        public FilterExistentAction() {
            super(
                RefactoringLocalize.directoryChooserHideNonExistentCheckboxText(),
                RefactoringLocalize.directoryChooserHideNonExistentCheckboxText().map(Presentation.NO_MNEMONIC),
                PlatformIconGroup.generalFilter()
            );
        }

        @Override
        public boolean isSelected(AnActionEvent e) {
            return myFilterExisting;
        }

        @Override
        @RequiredUIAccess
        public void setSelected(AnActionEvent e, boolean state) {
            myFilterExisting = state;
            DirectoryChooserItem selectedItem = myView.getSelectedItem();
            PsiDirectory directory = selectedItem != null ? selectedItem.getDirectory() : null;
            if (directory == null && myDefaultSelection != null) {
                directory = myDefaultSelection;
            }
            myView.clearItems();
            int idx = 0;
            int selectionId = -1;
            for (DirectoryChooserItem item : myItems) {
                if (myFilterExisting) {
                    if (!item.isExisting()) {
                        continue;
                    }
                }
                if (item.getDirectory() == directory) {
                    selectionId = idx;
                }
                idx++;
                myView.addItem(item);
            }
            buildFragments();
            myView.listFilled();
            if (selectionId < 0) {
                myView.clearSelection();
                if (myView.getItemsSize() > 0) {
                    myView.selectItemByIndex(0);
                }
            }
            else {
                myView.selectItemByIndex(selectionId);
            }
            enableButtons();
            myView.getComponent().repaint();
        }
    }
}
