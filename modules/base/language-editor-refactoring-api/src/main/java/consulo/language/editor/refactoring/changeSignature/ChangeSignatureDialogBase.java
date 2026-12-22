/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.changeSignature;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.concurrent.coroutine.DisposableCoroutineScope;
import consulo.application.concurrent.coroutine.ReadLock;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.document.Document;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.ComboBoxVisibilityPanel;
import consulo.language.editor.refactoring.ui.DelegationPanel;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.editor.ui.VisibilityPanelBase;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.PsiCodeFragment;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.*;
import consulo.ui.event.TableSelectEvent;
import consulo.ui.event.details.MouseInputDetails;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.AnActionWithSyncUpdate;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.toolbar.*;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.TabbedLayout;
import consulo.ui.layout.TableLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.step.CompletableFutureStep;
import consulo.util.lang.Pair;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The Change Signature dialog. The parameters are rows of a table; the selected one shows its
 * {@link ParameterRowEditor} under its row.
 * <p/>
 * {@link #calculateSignature()} runs under a read action off the UI thread, so it may use only the state the
 * dialog keeps for it: {@link #getMethodName()}, {@link #getVisibility()}, {@link #getItems()},
 * {@link #getParameters()}, {@link #isGenerateDelegate()} and the code fragments of the items.
 */
public abstract class ChangeSignatureDialogBase<
    ParamInfo extends ParameterInfo,
    Method extends PsiElement,
    Visibility,
    Descriptor extends MethodDescriptor<ParamInfo, Visibility>,
    Item extends ParameterTableModelItemBase<ParamInfo>
    > extends RefactoringDialogDescriptor {

    /**
     * Returned by {@link #validateAndCommitData()} to keep the dialog open without showing an error.
     */
    protected static final LocalizeValue EXIT_SILENTLY = LocalizeValue.empty();

    private static final long UPDATE_SIGNATURE_DELAY_MS = 100;

    protected final Descriptor myMethod;
    protected final PsiElement myDefaultValueContext;
    private final boolean myAllowDelegation;
    private final int myOriginalParameterCount;

    private volatile List<Item> myItems = List.of();
    private volatile String myMethodName;
    private volatile @Nullable Visibility myVisibility;
    private volatile boolean myGenerateDelegate;

    protected @Nullable EditorBox myNameBox;
    protected @Nullable EditorBox myReturnTypeBox;
    protected @Nullable PsiCodeFragment myReturnTypeCodeFragment;
    protected @Nullable VisibilityPanelBase<Visibility> myVisibilityPanel;
    protected @Nullable Set<Method> myMethodsToPropagateParameters;

    private @Nullable DelegationPanel myDelegationPanel;
    private @Nullable EditorBox mySignatureBox;
    private @Nullable Table<Item> myTable;
    private @Nullable MutableFlatDataModel<Item> myModel;
    private @Nullable Item myEditedItem;
    private @Nullable Item myOpenedByMouse;
    private @Nullable ParameterRowEditor myRowEditor;
    private @Nullable MethodNodeBase<Method> myPropagationRoot;
    private @Nullable Disposable myUIDisposable;
    private @Nullable ScheduledFuture<?> myScheduledUpdate;
    private int mySignatureRequest;

    protected abstract LanguageFileType getFileType();

    /**
     * @param parameter an existing parameter of the method, or {@code null} for a parameter the user adds
     */
    protected abstract Item createItem(@Nullable ParamInfo parameter);

    protected abstract BaseRefactoringProcessor createRefactoringProcessor();

    protected abstract PsiCodeFragment createReturnTypeCodeFragment();

    @RequiredUIAccess
    protected abstract ParameterRowEditor createRowEditor(Item item);

    protected abstract @Nullable CallerChooserBase<Method> createCallerChooser(
        LocalizeValue title,
        @Nullable MethodNodeBase<Method> previousRoot,
        Consumer<Set<Method>> callback
    );

    /**
     * @return {@code null} when the data is valid, {@link #EXIT_SILENTLY} to keep the dialog open quietly, otherwise
     * the error to show
     */
    @RequiredUIAccess
    protected abstract @Nullable LocalizeValue validateAndCommitData();

    @RequiredReadAction
    protected abstract String calculateSignature();

    @RequiredUIAccess
    protected abstract VisibilityPanelBase<Visibility> createVisibilityControl();

    public ChangeSignatureDialogBase(Project project, Descriptor method, boolean allowDelegation, PsiElement defaultValueContext) {
        super(project, ChangeSignatureHandler.REFACTORING_NAME);
        myMethod = method;
        myDefaultValueContext = defaultValueContext;
        myAllowDelegation = allowDelegation;
        myMethodName = method.getName();
        myVisibility = method.getVisibility();
        myOriginalParameterCount = method.getParametersCount();

        setParameterInfos(method.getParameters());
    }

    public void setParameterInfos(List<ParamInfo> parameterInfos) {
        List<Item> items = new ArrayList<>(parameterInfos.size());
        for (ParamInfo info : parameterInfos) {
            items.add(createItem(info));
        }
        myItems = List.copyOf(items);

        MutableFlatDataModel<Item> model = myModel;
        if (model != null) {
            closeRowEditor();
            model.replaceAll(items);
            updateSignature();
        }
    }

    public List<Item> getItems() {
        return myItems;
    }

    public List<ParamInfo> getParameters() {
        List<Item> items = myItems;
        List<ParamInfo> result = new ArrayList<>(items.size());
        for (Item item : items) {
            result.add(item.parameter);
        }
        return result;
    }

    protected String getMethodName() {
        return myMethodName.trim();
    }

    protected @Nullable Visibility getVisibility() {
        return myVisibility;
    }

    public boolean isGenerateDelegate() {
        return myAllowDelegation && myGenerateDelegate;
    }

    protected @Nullable Table<Item> getTable() {
        return myTable;
    }

    protected @Nullable Item getEditedItem() {
        return myEditedItem;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "refactoring.ChangeSignatureDialog";
    }

    @Override
    public @Nullable String getHelpId() {
        return "refactoring.changeSignature";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(750, 700);
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        myUIDisposable = uiDisposable;
        Disposer.register(uiDisposable, () -> {
            myUIDisposable = null;
            ScheduledFuture<?> scheduled = myScheduledUpdate;
            if (scheduled != null) {
                scheduled.cancel(false);
            }
        });

        DockLayout root = DockLayout.create();
        root.top(createNorthComponent());
        root.center(createMainComponent());

        VerticalLayout bottom = VerticalLayout.create();
        Component options = createOptionsComponent();
        if (options != null) {
            bottom.add(options);
        }
        bottom.add(createSignatureComponent());
        root.bottom(bottom);

        updateSignature();
        return root;
    }

    @RequiredUIAccess
    protected Component createNorthComponent() {
        TableLayout fields = TableLayout.create(StaticPosition.TOP);
        int column = 0;

        VisibilityPanelBase<Visibility> visibilityPanel = createVisibilityPanel();
        if (myMethod.canChangeVisibility() && visibilityPanel instanceof ComboBoxVisibilityPanel) {
            fields.add(visibilityPanel.getComponent(), TableLayout.cell(0, column++));
        }

        if (myMethod.canChangeReturnType() != MethodDescriptor.ReadWriteOption.None) {
            PsiCodeFragment fragment = createReturnTypeCodeFragment();
            myReturnTypeCodeFragment = fragment;
            Document document = Objects.requireNonNull(PsiDocumentManager.getInstance(myProject).getDocument(fragment));
            EditorBox returnTypeBox = createReturnTypeBox(document);
            myReturnTypeBox = returnTypeBox;
            if (myMethod.canChangeReturnType() == MethodDescriptor.ReadWriteOption.ReadWrite) {
                returnTypeBox.addValueListener(event -> updateSignature());
            }
            else {
                returnTypeBox.setEnabled(false);
            }
            fields.add(labeled(RefactoringLocalize.changesignatureReturnTypePrompt(), returnTypeBox), TableLayout.cell(0, column++).fill());
        }

        EditorBox nameBox = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .text(myMethod.getName())
            .fileType(getFileType())
            .build();
        nameBox.setId("changeSignatureName");
        nameBox.setEnabled(myMethod.canChangeName());
        if (myMethod.canChangeName()) {
            nameBox.addValueListener(event -> {
                String value = event.getValue();
                myMethodName = value == null ? "" : value;
                updateSignature();
            });
        }
        myNameBox = nameBox;
        fields.add(labeled(RefactoringLocalize.changesignatureNamePrompt(), nameBox), TableLayout.cell(0, column).fill());
        return fields;
    }

    @RequiredUIAccess
    protected EditorBox createReturnTypeBox(Document document) {
        return myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .document(document)
            .fileType(getFileType())
            .build();
    }

    @RequiredUIAccess
    private VisibilityPanelBase<Visibility> createVisibilityPanel() {
        VisibilityPanelBase<Visibility> panel = createVisibilityControl();
        panel.setVisibility(myMethod.getVisibility());
        panel.addListener(event -> {
            myVisibility = panel.getVisibility();
            updateSignature();
        });
        myVisibilityPanel = panel;
        return panel;
    }

    @RequiredUIAccess
    private Component createMainComponent() {
        DockLayout parameters = DockLayout.create();
        if (myMethod.canChangeParameters()) {
            parameters.center(createParametersComponent());
        }

        VisibilityPanelBase<Visibility> visibilityPanel = myVisibilityPanel;
        if (myMethod.canChangeVisibility() && visibilityPanel != null && !(visibilityPanel instanceof ComboBoxVisibilityPanel)) {
            if (myMethod.canChangeParameters()) {
                parameters.right(visibilityPanel.getComponent());
            }
            else {
                parameters.center(visibilityPanel.getComponent());
            }
        }

        List<Pair<LocalizeValue, Component>> tabs = createAdditionalTabs();
        if (tabs.isEmpty()) {
            return parameters;
        }

        TabbedLayout tabbedLayout = TabbedLayout.create();
        tabbedLayout.addTab(RefactoringLocalize.parametersBorderTitle(), parameters);
        for (Pair<LocalizeValue, Component> tab : tabs) {
            tabbedLayout.addTab(tab.getFirst(), tab.getSecond());
        }
        return tabbedLayout;
    }

    @RequiredUIAccess
    protected List<Pair<LocalizeValue, Component>> createAdditionalTabs() {
        return List.of();
    }

    @RequiredUIAccess
    protected @Nullable Component createOptionsComponent() {
        if (!myAllowDelegation) {
            return null;
        }

        DelegationPanel delegationPanel = new DelegationPanel() {
            @Override
            @RequiredUIAccess
            protected void stateModified() {
                myGenerateDelegate = isGenerateDelegate();
                refreshRows();
                updateSignature();
            }
        };
        myDelegationPanel = delegationPanel;
        return delegationPanel.getComponent();
    }

    @RequiredUIAccess
    protected Component createParametersComponent() {
        MutableFlatDataModel<Item> model = FlatDataModel.of(myItems);
        myModel = model;

        Table<Item> table = Table.create(model);
        table.setId("changeSignatureParameters");
        table.setShowHeader(false);
        table.addColumn(LocalizeValue.empty(), item -> item).setRenderer((presentation, renderItem) -> {
            Item item = renderItem.getValue();
            if (item != null) {
                presentation.append(getRowPresentation(item));
            }
        });
        table.setDetailsRenderer(this::createRowEditorComponent);
        table.addSelectListener(this::onRowSelected);
        table.addRowClickListener(event -> onRowClicked(event.getValue()));
        myTable = table;

        customizeParametersTable(table);

        ToolbarDecoratorBuilder<Item> builder = myProject.getApplication()
            .getInstance(ToolbarDecoratorBuilderFactory.class)
            .create(table)
            .addOrReplaceAction(new ParameterAddAction())
            .addOrReplaceAction(new ParameterRemoveAction())
            .addOrReplaceAction(new ParameterUpAction())
            .addOrReplaceAction(new ParameterDownAction())
            .disableAction(EditAction.class);
        if (isPropagateParametersSupported()) {
            builder.addExtraAction(new PropagateParametersAction());
        }
        return builder.build();
    }

    protected void customizeParametersTable(Table<Item> table) {
    }

    /**
     * The one-line text of a parameter row. The default is the text of the type fragment followed by the name.
     */
    @RequiredUIAccess
    protected LocalizeValue getRowPresentation(Item item) {
        String type = getFragmentText(item.typeCodeFragment);
        String name = item.parameter.getName();
        return LocalizeValue.of(type.isEmpty() ? name : type + " " + name);
    }

    protected String getFragmentText(@Nullable PsiCodeFragment fragment) {
        if (fragment == null) {
            return "";
        }
        Document document = PsiDocumentManager.getInstance(myProject).getDocument(fragment);
        return document == null ? "" : document.getText().trim();
    }

    protected boolean isEmptyRow(Item item) {
        return false;
    }

    protected boolean isPropagateParametersSupported() {
        return false;
    }

    @RequiredUIAccess
    private Component createRowEditorComponent(Item item) {
        ParameterRowEditor editor = createRowEditor(item);
        editor.addChangeListener(() -> {
            editor.commit();
            updateSignature();
        });
        myRowEditor = editor;
        myEditedItem = item;
        return editor.getComponent();
    }

    @RequiredUIAccess
    private void onRowSelected(TableSelectEvent<Item> event) {
        Item item = event.getValue();
        boolean opened = item != null && myEditedItem != item;
        showRowEditor(item);
        // the click of this selection comes next - it must not hide what it has just opened
        myOpenedByMouse = opened && event.getInputDetails() instanceof MouseInputDetails ? item : null;
    }

    /**
     * A click on a row opens its editor, a click on the row of the open editor hides it.
     */
    @RequiredUIAccess
    private void onRowClicked(@Nullable Item item) {
        Item openedByMouse = myOpenedByMouse;
        myOpenedByMouse = null;
        if (item == null || item == openedByMouse) {
            return;
        }

        if (myEditedItem == item) {
            closeRowEditor();
        }
        else {
            showRowEditor(item);
        }
    }

    @RequiredUIAccess
    private void showRowEditor(@Nullable Item item) {
        Table<Item> table = myTable;
        if (table == null || myEditedItem == item) {
            return;
        }

        closeRowEditor();
        if (item != null) {
            myEditedItem = item;
            table.setDetailsVisible(item, true);
        }
    }

    @RequiredUIAccess
    private void closeRowEditor() {
        Item item = myEditedItem;
        ParameterRowEditor editor = myRowEditor;
        myEditedItem = null;
        myRowEditor = null;
        if (editor != null) {
            editor.commit();
        }

        Table<Item> table = myTable;
        MutableFlatDataModel<Item> model = myModel;
        if (item != null && table != null) {
            table.setDetailsVisible(item, false);
            if (model != null && model.indexOf(item) >= 0) {
                model.update(item);
            }
        }
    }

    @RequiredUIAccess
    private void focusRowEditor(Item item) {
        ParameterRowEditor editor = myRowEditor;
        if (editor != null && myEditedItem == item) {
            HasFocus component = editor.getPreferredFocusedComponent();
            if (component != null) {
                component.focus();
            }
        }
    }

    @RequiredUIAccess
    private void refreshRows() {
        MutableFlatDataModel<Item> model = myModel;
        if (model == null) {
            return;
        }
        for (Item item : myItems) {
            if (item != myEditedItem) {
                model.update(item);
            }
        }
    }

    @RequiredUIAccess
    private void moveItem(Item item, int delta) {
        MutableFlatDataModel<Item> model = myModel;
        Table<Item> table = myTable;
        List<Item> items = new ArrayList<>(myItems);
        int index = items.indexOf(item);
        int newIndex = index + delta;
        if (model == null || table == null || index < 0 || newIndex < 0 || newIndex >= items.size()) {
            return;
        }

        closeRowEditor();
        items.remove(index);
        items.add(newIndex, item);
        myItems = List.copyOf(items);
        model.replaceAll(items);
        table.select(item);
        showRowEditor(item);
        updateSignature();
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        Table<Item> table = myTable;
        if (table != null && !myItems.isEmpty()) {
            return table;
        }
        return myNameBox;
    }

    @RequiredUIAccess
    private Component createSignatureComponent() {
        EditorBox signatureBox = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .viewer()
            .multiline()
            .fileType(getFileType())
            .build();
        signatureBox.setId("changeSignaturePreview");
        signatureBox.setSize(new Size2D(-1, 130));
        mySignatureBox = signatureBox;
        LabeledLayout layout = LabeledLayout.create(RefactoringLocalize.signaturePreviewBorderTitle(), signatureBox);
        layout.addStyle(LabeledLayoutStyle.NO_INDENT);
        return layout;
    }

    /**
     * Recomputes the signature preview a moment after the last call.
     */
    @RequiredUIAccess
    public void updateSignature() {
        if (myUIDisposable == null || mySignatureBox == null) {
            return;
        }

        ScheduledFuture<?> scheduled = myScheduledUpdate;
        if (scheduled != null) {
            scheduled.cancel(false);
        }

        UIAccess uiAccess = UIAccess.current();
        myScheduledUpdate = uiAccess.getScheduler()
            .schedule(this::doUpdateSignature, ModalityState.any(), UPDATE_SIGNATURE_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    @RequiredUIAccess
    private void doUpdateSignature() {
        Disposable uiDisposable = myUIDisposable;
        if (uiDisposable == null) {
            return;
        }

        ParameterRowEditor editor = myRowEditor;
        if (editor != null) {
            editor.commit();
        }

        int request = ++mySignatureRequest;
        CompletableFuture<Object> committed = new CompletableFuture<>();
        PsiDocumentManager.getInstance(myProject).performWhenAllCommitted(() -> committed.complete(this));

        DisposableCoroutineScope.launchAsync(
            myProject.coroutineContext(),
            uiDisposable,
            () -> Coroutine
                .first(CompletableFutureStep.<Object, Object>await(ignored -> committed))
                .then(ReadLock.<Object, String>apply(ignored -> calculateSignature()))
                .then(UIAction.<String, Object>apply(signature -> {
                    EditorBox signatureBox = mySignatureBox;
                    if (request == mySignatureRequest && signatureBox != null) {
                        signatureBox.setValue(signature);
                    }
                    return null;
                }))
        );
    }

    protected boolean mayPropagateParameters() {
        List<ParamInfo> infos = getParameters();
        if (infos.size() <= myOriginalParameterCount) {
            return false;
        }
        for (int i = 0; i < myOriginalParameterCount; i++) {
            if (infos.get(i).getOldIndex() != i) {
                return false;
            }
        }
        return true;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        closeRowEditor();

        LocalizeValue message = validateAndCommitData();
        if (message != null) {
            if (message.isNotEmpty()) {
                setErrorText(message);
            }
            return;
        }

        if (myMethodsToPropagateParameters != null && !mayPropagateParameters()) {
            myMethodsToPropagateParameters = null;
            UIAccess uiAccess = UIAccess.current();
            MessageBoxes.okWarning(RefactoringLocalize.changesignatureParametersWontPropagate())
                .title(ChangeSignatureHandler.REFACTORING_NAME)
                .showAsync(Objects.requireNonNullElse(myTable, Objects.requireNonNull(myNameBox)))
                .whenComplete((value, error) -> uiAccess.give(() -> invokeRefactoring(createRefactoringProcessor())));
            return;
        }

        invokeRefactoring(createRefactoringProcessor());
    }

    private final class ParameterAddAction extends AddAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doAdd(AnActionEvent e) {
            MutableFlatDataModel<Item> model = myModel;
            Table<Item> table = myTable;
            if (model == null || table == null) {
                return;
            }

            closeRowEditor();
            Item item = createItem(null);
            List<Item> items = new ArrayList<>(myItems);
            items.add(item);
            myItems = List.copyOf(items);
            model.add(item);
            table.select(item);
            showRowEditor(item);
            focusRowEditor(item);
            updateSignature();
        }
    }

    private final class ParameterRemoveAction extends RemoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doRemove(Item value, AnActionEvent e) {
            MutableFlatDataModel<Item> model = myModel;
            Table<Item> table = myTable;
            if (model == null || table == null) {
                return;
            }

            List<Item> items = new ArrayList<>(myItems);
            int index = items.indexOf(value);
            if (index < 0) {
                return;
            }

            closeRowEditor();
            items.remove(index);
            myItems = List.copyOf(items);
            model.remove(value);
            if (!items.isEmpty()) {
                Item next = items.get(Math.min(index, items.size() - 1));
                table.select(next);
                showRowEditor(next);
            }
            updateSignature();
        }
    }

    private final class ParameterUpAction extends UpMoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doUp(Item value, AnActionEvent e) {
            moveItem(value, -1);
        }
    }

    private final class ParameterDownAction extends DownMoveAction<Item> {
        @Override
        @RequiredUIAccess
        protected void doDown(Item value, AnActionEvent e) {
            moveItem(value, 1);
        }
    }

    private final class PropagateParametersAction extends DumbAwareAction implements AnActionWithSyncUpdate {
        private PropagateParametersAction() {
            super(RefactoringLocalize.changesignaturePropagateParametersTitle(), LocalizeValue.empty(), PlatformIconGroup.nodesParameter());
        }

        @Override
        @RequiredUIAccess
        public void actionPerformed(AnActionEvent e) {
            CallerChooserBase<Method> chooser = createCallerChooser(
                RefactoringLocalize.changesignatureParameterCallerChooser(),
                myPropagationRoot,
                callers -> myMethodsToPropagateParameters = callers
            );
            if (chooser == null) {
                return;
            }
            myPropagationRoot = chooser.getRoot();
            chooser.showAsync();
        }

        @Override
        public void update(AnActionEvent e) {
            e.getPresentation().setEnabled(!isGenerateDelegate() && mayPropagateParameters());
        }
    }

    @RequiredUIAccess
    private static Component labeled(LocalizeValue label, Component component) {
        Label labelComponent = Label.create(label);
        labelComponent.setTarget(component);

        DockLayout layout = DockLayout.create();
        layout.top(labelComponent);
        layout.center(component);
        return layout;
    }
}
