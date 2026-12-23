/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.extractMethod;

import consulo.application.ApplicationPropertiesComponent;
import consulo.disposer.Disposable;
import consulo.language.editor.codeFragment.CodeFragment;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.UnifiedAbstractParameterTablePanel;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Size2D;
import consulo.ui.Table;
import consulo.ui.TextBox;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.dialog.Dialog;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogOkAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Asks for the name, visibility and parameters of an extracted method. Subclasses add parameter columns
 * ({@link #addParameterColumns}) and richer variable data ({@link #innerCreateVariableDataByNames}).
 *
 * @param <T> the visibility type, {@link Object} when the language has none
 */
public class AbstractExtractMethodDialog<T> extends DialogDescriptor implements ExtractMethodSettings<T> {
    protected final Project myProject;
    protected final CodeFragment myFragment;
    protected final ExtractMethodValidator myValidator;
    protected final ExtractMethodDecorator<T> myDecorator;

    protected AbstractVariableData[] myVariableData;
    private final Map<String, AbstractVariableData> myVariablesMap;

    private final String myDefaultName;
    private final T[] myVisibilityVariants;
    private final List<String> myOutputVariables;
    private final FileType myFileType;

    private @Nullable TextBox myMethodNameBox;
    private @Nullable ComboBox<T> myVisibilityComboBox;
    protected @Nullable EditorBox mySignatureBox;
    private @Nullable Label myOutputVariablesLabel;
    private @Nullable UnifiedAbstractParameterTablePanel<AbstractVariableData> myParametersPanel;

    private @Nullable Dialog myDialog;
    private boolean myNameConfirmed;

    public AbstractExtractMethodDialog(
        Project project,
        String defaultName,
        CodeFragment fragment,
        T[] visibilityVariants,
        ExtractMethodValidator validator,
        ExtractMethodDecorator<T> decorator,
        FileType type
    ) {
        super(RefactoringLocalize.extractMethodTitle());
        myProject = project;
        myDefaultName = defaultName;
        myFragment = fragment;
        myVisibilityVariants = visibilityVariants;
        myValidator = validator;
        myDecorator = decorator;
        myFileType = type;

        List<String> arguments = new ArrayList<>(fragment.getInputVariables());
        Collections.sort(arguments);
        myOutputVariables = new ArrayList<>(fragment.getOutputVariables());
        Collections.sort(myOutputVariables);

        myVariableData = innerCreateVariableDataByNames(arguments);
        myVariablesMap = createVariableMap(myVariableData);
    }

    protected AbstractVariableData[] innerCreateVariableDataByNames(List<String> args) {
        return createVariableDataByNames(args);
    }

    public static AbstractVariableData[] createVariableDataByNames(List<String> args) {
        AbstractVariableData[] datas = new AbstractVariableData[args.size()];
        for (int i = 0; i < args.size(); i++) {
            AbstractVariableData data = new AbstractVariableData();
            String name = args.get(i);
            data.originalName = name;
            data.name = name;
            data.passAsParameter = true;
            datas[i] = data;
        }
        return datas;
    }

    public static Map<String, AbstractVariableData> createVariableMap(AbstractVariableData[] data) {
        Map<String, AbstractVariableData> map = new HashMap<>();
        for (AbstractVariableData variableData : data) {
            map.put(variableData.getOriginalName(), variableData);
        }
        return map;
    }

    /**
     * @return whether the user chose to extract
     */
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAsync() {
        Dialog dialog = myProject.getApplication().getInstance(DialogService.class).build(myProject, this);
        myDialog = dialog;
        return dialog.showAsync().handle((value, error) -> error == null && value != null);
    }

    @Override
    public @Nullable String getHelpId() {
        return "refactoring.extractMethod";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(560, 520);
    }

    @Override
    @RequiredUIAccess
    public Component createCenterComponent(Disposable uiDisposable) {
        TextBox nameBox = TextBox.create(myDefaultName);
        nameBox.addValueListener(event -> {
            myNameConfirmed = false;
            updateOutputVariables();
            updateSignature();
            updateOkButtonState();
        });
        myMethodNameBox = nameBox;

        DockLayout nameRow = DockLayout.create();
        if (myVisibilityVariants.length > 0) {
            ComboBox<T> visibilityComboBox = ComboBox.create(myVisibilityVariants);
            visibilityComboBox.setTextRenderer(visibility -> LocalizeValue.of(String.valueOf(visibility)));
            visibilityComboBox.setValue(getRememberedVisibility());
            visibilityComboBox.setVisible(myVisibilityVariants.length > 1);
            visibilityComboBox.addValueListener(event -> {
                rememberCurrentVisibility();
                updateSignature();
            });
            myVisibilityComboBox = visibilityComboBox;
            nameRow.left(visibilityComboBox);
        }
        nameRow.center(nameBox);

        VerticalLayout top = VerticalLayout.create();
        Label nameLabel = Label.create(RefactoringLocalize.refactoringExtractMethodDialogMethodName());
        nameLabel.setTarget(nameBox);
        top.add(nameLabel);
        top.add(nameRow);

        LabeledLayout parameters = LabeledLayout.create(RefactoringLocalize.refactoringExtractMethodDialogParameters(), createParametersComponent());
        parameters.addStyle(LabeledLayoutStyle.NO_INDENT);

        EditorBox signatureBox = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .viewer()
            .multiline()
            .fileType(myFileType)
            .build();
        signatureBox.setId("extractMethodSignaturePreview");
        signatureBox.setSize(new Size2D(-1, 80));
        mySignatureBox = signatureBox;
        LabeledLayout signature = LabeledLayout.create(RefactoringLocalize.refactoringExtractMethodDialogSignaturePreview(), signatureBox);
        signature.addStyle(LabeledLayoutStyle.NO_INDENT);

        Label outputVariablesLabel = Label.create(LocalizeValue.empty());
        myOutputVariablesLabel = outputVariablesLabel;
        LabeledLayout outputVariables =
            LabeledLayout.create(RefactoringLocalize.refactoringExtractMethodDialogOutputVariables(), outputVariablesLabel);
        outputVariables.addStyle(LabeledLayoutStyle.NO_INDENT);

        VerticalLayout bottom = VerticalLayout.create();
        bottom.add(signature);
        bottom.add(outputVariables);

        DockLayout root = DockLayout.create();
        root.top(top);
        root.center(parameters);
        root.bottom(bottom);

        updateOutputVariables();
        updateSignature();
        return root;
    }

    @RequiredUIAccess
    private Component createParametersComponent() {
        UnifiedAbstractParameterTablePanel<AbstractVariableData> panel = new UnifiedAbstractParameterTablePanel<>(myVariableData) {
            @Override
            @RequiredUIAccess
            protected void addColumns(Table<AbstractVariableData> table) {
                addParameterColumns(table);
            }

            @Override
            protected boolean isValidName(String name) {
                return myValidator.isValidName(name);
            }

            @Override
            @RequiredUIAccess
            protected void updateSignature() {
                myVariableData = getVariableData();
                updateOutputVariables();
                AbstractExtractMethodDialog.this.updateSignature();
            }
        };
        myParametersPanel = panel;
        return panel.createComponent();
    }

    /**
     * Adds the columns of the parameters table. The default is the "pass" check box and the name.
     */
    @RequiredUIAccess
    protected void addParameterColumns(Table<AbstractVariableData> table) {
        UnifiedAbstractParameterTablePanel<AbstractVariableData> panel = myParametersPanel;
        if (panel != null) {
            panel.addPassParameterColumn(table);
            panel.addNameColumn(table);
        }
    }

    /**
     * Redraws the row of {@code data} and the previews after one of its cells was edited.
     */
    @RequiredUIAccess
    protected final void parametersChanged(AbstractVariableData data) {
        UnifiedAbstractParameterTablePanel<AbstractVariableData> panel = myParametersPanel;
        if (panel != null) {
            panel.variableChanged(data);
        }
    }

    @RequiredUIAccess
    private void updateOutputVariables() {
        Label label = myOutputVariablesLabel;
        if (label == null) {
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (String variable : myOutputVariables) {
            AbstractVariableData data = myVariablesMap.get(variable);
            if (!builder.isEmpty()) {
                builder.append(", ");
            }
            builder.append(data != null ? data.getName() : variable);
        }
        label.setText(builder.isEmpty() ? RefactoringLocalize.refactoringExtractMethodDialogEmpty() : LocalizeValue.of(builder.toString()));
    }

    @RequiredUIAccess
    protected void updateSignature() {
        EditorBox signatureBox = mySignatureBox;
        if (signatureBox != null) {
            signatureBox.setValue(myDecorator.createMethodSignature(this));
        }
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return myValidator.isValidName(getMethodName());
    }

    @Override
    @RequiredUIAccess
    public boolean canHandle(AnAction action, @Nullable DialogValue value) {
        if (!(action instanceof DialogOkAction) || myNameConfirmed) {
            return true;
        }

        String error = myValidator.check(getMethodName());
        if (error == null) {
            return true;
        }

        MessageBoxes.okCancel()
            .asWarning()
            .title(RefactoringLocalize.warningTitle())
            .text(LocalizeValue.of(error + ". " + RefactoringLocalize.doYouWishToContinue().get()))
            .showAsync(myProject)
            .whenComplete((ok, throwable) -> {
                Dialog dialog = myDialog;
                if (Boolean.TRUE.equals(ok) && dialog != null) {
                    myNameConfirmed = true;
                    dialog.doOkAction(getOkValue());
                }
            });
        return false;
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        TextBox nameBox = myMethodNameBox;
        if (nameBox != null) {
            nameBox.selectAll();
        }
        return nameBox;
    }

    private String getPersistenceId() {
        return "visibility.combobox." + getClass().getName();
    }

    private void rememberCurrentVisibility() {
        T visibility = getVisibility();
        ApplicationPropertiesComponent.getInstance().setValue(getPersistenceId(), visibility == null ? null : visibility.toString());
    }

    private T getRememberedVisibility() {
        String stringValue = ApplicationPropertiesComponent.getInstance().getValue(getPersistenceId());
        for (T variant : myVisibilityVariants) {
            if (Objects.equals(variant.toString(), stringValue)) {
                return variant;
            }
        }
        return myVisibilityVariants[0];
    }

    @Override
    public String getMethodName() {
        TextBox nameBox = myMethodNameBox;
        String name = nameBox == null ? myDefaultName : nameBox.getValue();
        return name == null ? "" : name.trim();
    }

    @Override
    public AbstractVariableData[] getAbstractVariableData() {
        return myVariableData;
    }

    @Override
    public @Nullable T getVisibility() {
        ComboBox<T> comboBox = myVisibilityComboBox;
        return comboBox == null ? null : comboBox.getValue();
    }
}
