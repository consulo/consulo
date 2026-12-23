/*
 * Copyright 2013-2026 consulo.io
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
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.component.ProcessCanceledException;
import consulo.disposer.Disposable;
import consulo.ide.util.DirectoryChooserItem;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiManager;
import consulo.language.util.ModuleUtilCore;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.module.content.ProjectRootManager;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.project.ProjectPropertiesComponent;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.ListBox;
import consulo.ui.RenderItem;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.ui.UIAction;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.image.Image;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The destination directory chooser: the directories as a list, each with the module it belongs to, and a switch that
 * hides the directories whose path still has to be created.
 * <p>
 * Everything the list shows is read before the dialog opens; the dialog itself only maps the prepared rows to widgets.
 */
public class UnifiedDirectoryChooser extends DialogDescriptor {
    /**
     * A directory of the chooser with what the list shows for it, read in advance.
     */
    private record Row(
        DirectoryChooserItem item,
        String path,
        String presentableUrl,
        Image icon,
        @Nullable String moduleName,
        boolean existing,
        boolean underDefaultSelection
    ) {
    }

    private record Model(List<Row> rows, @Nullable Row defaultRow) {
    }

    private static final Logger LOG = Logger.getInstance(UnifiedDirectoryChooser.class);
    private static final Object NO_INPUT = new Object();

    private final Project myProject;
    private final Model myModel;
    private final MutableFlatDataModel<Row> myListModel = FlatDataModel.of(List.of());
    private final Map<Row, DirectoryChooserItem.PathFragment[]> myFragments = new HashMap<>();
    private boolean myFilterExisting;

    private @Nullable ListBox<Row> myList;
    private @Nullable Dialog myDialog;

    private UnifiedDirectoryChooser(Project project, LocalizeValue title, Model model) {
        super(title);
        myProject = project;
        myModel = model;
        ApplicationPropertiesComponent propertiesComponent = ApplicationPropertiesComponent.getInstance();
        myFilterExisting = propertiesComponent.isValueSet(DirectoryChooser.FILTER_NON_EXISTING)
            && propertiesComponent.isTrueValue(DirectoryChooser.FILTER_NON_EXISTING);
    }

    /**
     * Asks the user for one of the directories.
     *
     * @param postfixes the relative path still to be created under a directory, if any
     * @return the chosen directory, or {@code null} when the user cancelled
     */
    @RequiredUIAccess
    public static CompletableFuture<@Nullable PsiDirectory> chooseAsync(
        Project project,
        LocalizeValue title,
        PsiDirectory[] directories,
        @Nullable PsiDirectory defaultSelection,
        Map<PsiDirectory, String> postfixes
    ) {
        UIAccess uiAccess = UIAccess.current();
        CoroutineScope scope = CoroutineScope.of(project.coroutineContext());
        scope.putCopyableUserData(UIAccess.KEY, uiAccess);

        // the coroutine ends on one of its own threads, the caller goes on on the UI thread
        return Coroutine
            .first(ReadLock.<Object, Model>apply(ignored -> buildModel(project, directories, defaultSelection, postfixes)))
            .then(UIAction.<Model, @Nullable PsiDirectory>await(model -> new UnifiedDirectoryChooser(project, title, model).showAsync()))
            .runAsync(scope, NO_INPUT)
            .toFuture()
            .handleAsync((directory, error) -> {
                if (error != null) {
                    logFailure(error);
                    return null;
                }
                return directory;
            }, uiAccess);
    }

    private static void logFailure(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (!(cause instanceof ProcessCanceledException) && !(cause instanceof CancellationException)) {
            LOG.error(cause);
        }
    }

    @RequiredReadAction
    private static Model buildModel(
        Project project,
        PsiDirectory[] directories,
        @Nullable PsiDirectory defaultSelection,
        Map<PsiDirectory, String> postfixes
    ) {
        PsiDirectory selection = defaultSelection;
        if (selection == null) {
            selection = DirectoryChooser.getDefaultSelection(directories, project);
            if (selection == null && directories.length > 0) {
                selection = directories[0];
            }
        }
        int selectionIndex = -1;
        for (int i = 0; i < directories.length; i++) {
            if (directories[i].equals(selection)) {
                selectionIndex = i;
                break;
            }
        }
        if (selectionIndex < 0 && directories.length == 1) {
            selectionIndex = 0;
        }

        if (selectionIndex < 0) {
            // the source root which holds the default selection
            PsiManager manager = PsiManager.getInstance(project);
            for (VirtualFile sourceRoot : ProjectRootManager.getInstance(project).getContentSourceRoots()) {
                if (sourceRoot.isDirectory()) {
                    PsiDirectory directory = manager.findDirectory(sourceRoot);
                    if (directory != null && DirectoryChooser.isParent(selection, directory)) {
                        selection = directory;
                        break;
                    }
                }
            }
        }

        List<Row> rows = new ArrayList<>(directories.length);
        Row defaultRow = null;
        for (int i = 0; i < directories.length; i++) {
            PsiDirectory directory = directories[i];
            DirectoryChooserItem item = new DirectoryChooserItem(directory, postfixes.get(directory));
            VirtualFile virtualFile = directory.getVirtualFile();
            Module module = ModuleUtilCore.findModuleForFile(virtualFile, project);
            Row row = new Row(
                item,
                virtualFile.getPath(),
                item.getPresentableUrl(),
                item.getIcon(),
                module == null ? null : module.getName(),
                item.isExisting(),
                DirectoryChooser.isParent(directory, selection)
            );
            rows.add(row);
            if (i == selectionIndex) {
                defaultRow = row;
            }
        }

        // grouped by module, as the directory structure shows them
        rows.sort(
            Comparator.comparing(Row::moduleName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Row::path)
        );
        return new Model(rows, defaultRow);
    }

    @RequiredUIAccess
    private CompletableFuture<@Nullable PsiDirectory> showAsync() {
        Dialog dialog = myProject.getApplication().getInstance(DialogService.class).build(myProject, this);
        myDialog = dialog;
        return dialog.showAsync().handle((value, error) -> error == null && value != null ? onChosen() : null);
    }

    @RequiredUIAccess
    private @Nullable PsiDirectory onChosen() {
        ListBox<Row> list = myList;
        Row row = list == null ? null : list.getValue();
        ApplicationPropertiesComponent.getInstance()
            .setValue(DirectoryChooser.FILTER_NON_EXISTING, String.valueOf(myFilterExisting));
        if (row == null) {
            return null;
        }
        myProject.getInstance(ProjectPropertiesComponent.class).setValue(DirectoryChooser.DEFAULT_SELECTION, row.path());
        return row.item().getDirectory();
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        CheckBox filterBox = CheckBox.create(RefactoringLocalize.directoryChooserHideNonExistentCheckboxText(), myFilterExisting);

        ListBox<Row> list = ListBox.create(myListModel);
        list.setRenderer(this::render);
        list.addValueListener(event -> updateOkButtonState());
        list.addDoubleClickListener(event -> {
            Dialog dialog = myDialog;
            if (dialog != null && event.getValue() != null) {
                dialog.doOkAction(getOkValue());
            }
        });
        myList = list;

        filterBox.addValueListener(event -> {
            myFilterExisting = Boolean.TRUE.equals(event.getValue());
            fill(list.getValue());
        });

        fill(myModel.defaultRow());

        DockLayout layout = DockLayout.create();
        layout.top(filterBox);
        layout.center(ScrollableLayout.create(list));
        return layout;
    }

    /**
     * Shows the rows the filter lets through, keeping the given row selected when it is one of them.
     */
    @RequiredUIAccess
    private void fill(@Nullable Row preferred) {
        List<Row> visible = new ArrayList<>(myModel.rows().size());
        for (Row row : myModel.rows()) {
            if (!myFilterExisting || row.existing()) {
                visible.add(row);
            }
        }

        List<String> urls = new ArrayList<>(visible.size());
        for (Row row : visible) {
            urls.add(row.presentableUrl());
        }
        List<DirectoryChooserItem.PathFragment[]> fragments = DirectoryChooserItem.buildFragments(urls);
        myFragments.clear();
        for (int i = 0; i < visible.size(); i++) {
            myFragments.put(visible.get(i), fragments.get(i));
        }

        myListModel.removeAll();
        for (Row row : visible) {
            myListModel.add(row);
        }

        ListBox<Row> list = myList;
        if (list != null) {
            list.setValue(chooseSelection(visible, preferred));
        }
        updateOkButtonState();
    }

    private static @Nullable Row chooseSelection(List<Row> visible, @Nullable Row preferred) {
        if (preferred != null && visible.contains(preferred)) {
            return preferred;
        }
        for (Row row : visible) {
            if (row.underDefaultSelection()) {
                return row;
            }
        }
        return visible.isEmpty() ? null : visible.get(0);
    }

    @RequiredUIAccess
    private void render(TextItemPresentation presentation, RenderItem<Row> item) {
        Row row = item.getValue();
        if (row == null) {
            return;
        }
        DirectoryChooserItem.PathFragment[] fragments = myFragments.get(row);
        if (fragments == null || fragments.length == 0) {
            presentation.append(row.presentableUrl());
        }
        else {
            for (DirectoryChooserItem.PathFragment fragment : fragments) {
                presentation.append(fragment.text(), fragment.common() ? TextAttribute.REGULAR : TextAttribute.REGULAR_BOLD);
            }
        }
        presentation.withIcon(row.icon());
        String moduleName = row.moduleName();
        if (moduleName != null) {
            presentation.withSuffix(LocalizeValue.of(moduleName), PlatformIconGroup.nodesModule());
        }
    }

    @Override
    public boolean doUpdateOkButtonState() {
        ListBox<Row> list = myList;
        return list != null && list.getValue() != null;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "chooseDestDirectoryDialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(500, 400);
    }

    @Override
    @RequiredUIAccess
    public Component getPreferredFocusedComponent() {
        return myList;
    }
}
