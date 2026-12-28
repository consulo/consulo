/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.template.setting;

import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.disposer.Disposable;
import consulo.document.Document;
import consulo.language.editor.DaemonCodeAnalyzer;
import consulo.language.editor.impl.internal.template.TemplateEditorUtil;
import consulo.language.editor.impl.internal.template.TemplateImpl;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.TemplateOptionalProcessor;
import consulo.language.editor.template.Variable;
import consulo.language.editor.template.context.TemplateContextType;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.Button;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The abbreviation, the text and the options of one template. Changes go to the shown draft at once.
 */
final class LiveTemplateEditorPanel implements PseudoComponent, Disposable {
    private final @Nullable Project myProject;
    private final DialogService myDialogService;
    private final List<TemplateOptionalProcessor> myProcessors;
    private final Supplier<ExpandKey> myDefaultKey;
    private final Runnable myChangeListener;

    private final TextBox myKeyBox = TextBox.create();
    private final TextBox myDescriptionBox = TextBox.create();
    private final EditorBox myTextBox;
    private final Button myVariablesButton;
    private final Label myContextLabel = Label.create();
    private final Hyperlink myContextLink;
    private final ComboBox<ExpandKey> myExpandBox = ComboBox.create(ExpandKey.values());
    private final CheckBox myReformatBox;
    private final VerticalLayout myProcessorsLayout = VerticalLayout.create(Space.SMALL);
    private final DockLayout myLayout = DockLayout.create(Space.MEDIUM);

    private final Map<String, Variable> myKnownVariables = new HashMap<>();

    private @Nullable LiveTemplateDraft myDraft;
    private @Nullable PsiFile myTextFile;
    private boolean myUpdating;

    /**
     * @param changeListener called after a change of the shown draft
     */
    @RequiredUIAccess
    LiveTemplateEditorPanel(
        @Nullable Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        DialogService dialogService,
        List<TemplateOptionalProcessor> processors,
        Supplier<ExpandKey> defaultKey,
        @RequiredUIAccess Runnable changeListener
    ) {
        myProject = project;
        myDialogService = dialogService;
        myProcessors = processors;
        myDefaultKey = defaultKey;
        myChangeListener = changeListener;

        Component form = FormBuilder.create()
            .addLabeled(CodeInsightLocalize.dialogEditTemplateLabelAbbreviation(), myKeyBox)
            .addLabeled(CodeInsightLocalize.dialogEditTemplateLabelDescription(), myDescriptionBox)
            .build();

        myTextBox = editorBoxBuilderFactory.create(project)
            .document(EditorFactory.getInstance().createDocument(""))
            .fileType(PlainTextFileType.INSTANCE)
            .multiline()
            .editorFont()
            .customize(this::customizeEditor)
            .build();

        Label textLabel = Label.create(CodeInsightLocalize.dialogEditTemplateTemplateTextTitle());
        textLabel.setTarget(myTextBox);
        myVariablesButton = Button.create(CodeInsightLocalize.dialogEditTemplateButtonEditVariables(), event -> editVariables());
        DockLayout textHeader = DockLayout.create(Space.MEDIUM);
        textHeader.left(textLabel);
        textHeader.right(myVariablesButton);

        DockLayout text = DockLayout.create(Space.SMALL);
        text.top(textHeader);
        text.center(myTextBox);

        myContextLink = Hyperlink.create(CodeInsightLocalize.linkLiveTemplateChangeContext(), event -> editContexts());
        DockLayout contexts = DockLayout.create(Space.MEDIUM);
        contexts.center(myContextLabel);
        contexts.right(myContextLink);

        myExpandBox.setTextRenderer(key -> key == null ? LocalizeValue.empty() : key.getTitle(myDefaultKey.get()));
        Label expandLabel = Label.create(CodeInsightLocalize.dialogEditTemplateLabelExpandWith());
        expandLabel.setTarget(myExpandBox);
        HorizontalLayout expandRow = HorizontalLayout.create(Space.MEDIUM);
        expandRow.add(expandLabel);
        expandRow.add(myExpandBox);
        myReformatBox = CheckBox.create(CodeInsightLocalize.dialogEditTemplateCheckboxReformatAccordingToStyle());

        VerticalLayout options = VerticalLayout.create(Space.SMALL);
        options.add(contexts);
        options.add(expandRow);
        options.add(myReformatBox);
        options.add(myProcessorsLayout);

        myLayout.top(form);
        myLayout.center(text);
        myLayout.bottom(options);

        myKeyBox.addValueListener(event -> change(template -> template.setKey(StringUtil.notNullize(event.getValue()).trim())));
        myDescriptionBox.addValueListener(
            event -> change(template -> template.setDescription(StringUtil.notNullize(event.getValue()).trim()))
        );
        myTextBox.addValueListener(event -> change(template -> setText(template, StringUtil.notNullize(event.getValue()))));
        myExpandBox.addValueListener(event -> change(template -> template.setShortcutChar(myExpandBox.getValueOrError().getChar())));
        myReformatBox.addValueListener(event -> change(template -> template.setToReformat(myReformatBox.getValueOrError())));

        myLayout.setVisible(false);
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myLayout;
    }

    @RequiredUIAccess
    private void change(@RequiredUIAccess Consumer<TemplateImpl> change) {
        LiveTemplateDraft draft = myDraft;
        if (draft == null || myUpdating) {
            return;
        }

        change.accept(draft.getTemplate());
        draft.touch();
        myChangeListener.run();
    }

    @Nullable LiveTemplateDraft getDraft() {
        return myDraft;
    }

    /**
     * Shows the draft, also when it is shown already and was changed from outside.
     */
    @RequiredUIAccess
    void show(@Nullable LiveTemplateDraft draft) {
        myDraft = draft;
        forgetTextFile();
        myKnownVariables.clear();
        myLayout.setVisible(draft != null);
        if (draft == null) {
            return;
        }

        TemplateImpl template = draft.getTemplate();
        rememberVariables(template);
        myUpdating = true;
        try {
            myKeyBox.setValue(template.getKey());
            myDescriptionBox.setValue(StringUtil.notNullize(template.getDescription()));
            myExpandBox.setValue(ExpandKey.of(template.getShortcutChar()));
            myReformatBox.setValue(template.isToReformat());
            showProcessors(template);
            showText(template);
        }
        finally {
            myUpdating = false;
        }
        updateVariablesButton();
        updateContexts();
    }

    /**
     * The title of the key for all templates is a part of the list.
     */
    @RequiredUIAccess
    void updateDefaultKey() {
        if (myExpandBox.getValue() == ExpandKey.DEFAULT) {
            myUpdating = true;
            try {
                myExpandBox.setValue(ExpandKey.TAB);
                myExpandBox.setValue(ExpandKey.DEFAULT);
            }
            finally {
                myUpdating = false;
            }
        }
    }

    @RequiredUIAccess
    void focusKey() {
        myKeyBox.focus();
        myKeyBox.selectAll();
    }

    /**
     * The options belong to the plugins, and a template has only those it was made with.
     */
    @RequiredUIAccess
    private void showProcessors(TemplateImpl template) {
        myProcessorsLayout.removeAll();
        for (TemplateOptionalProcessor processor : myProcessors) {
            if (processor.isVisible(template)) {
                CheckBox box = CheckBox.create(processor.getOptionText(), processor.isEnabled(template));
                box.addValueListener(event -> change(changed -> processor.setEnabled(changed, box.getValueOrError())));
                myProcessorsLayout.add(box);
            }
        }
    }

    /**
     * The document of the last template is not changed, so its undo does not bring the text of another one.
     */
    @RequiredUIAccess
    private void showText(TemplateImpl template) {
        myTextBox.setDocument(createDocument(template), PlainTextFileType.INSTANCE);
    }

    private Document createDocument(TemplateImpl template) {
        List<TemplateContextType> contexts = LiveTemplateContexts.getEnabled(template);
        return contexts.isEmpty() || myProject == null
            ? EditorFactory.getInstance().createDocument(template.getString())
            : contexts.getFirst().createDocument(template.getString(), myProject);
    }

    private void customizeEditor(EditorEx editor) {
        editor.setHorizontalScrollbarVisible(true);
        editor.setVerticalScrollbarVisible(true);
        editor.getCaretModel().moveToOffset(0);

        LiveTemplateDraft draft = myDraft;
        if (draft != null) {
            TemplateEditorUtil.setHighlighter(editor, draft.getTemplate().getTemplateContext());
            disableAnalysis(editor);
        }
    }

    /**
     * The variables would be shown as errors, they are not a part of the language.
     */
    private void disableAnalysis(EditorEx editor) {
        PsiFile file = myProject == null ? null : PsiDocumentManager.getInstance(myProject).getPsiFile(editor.getDocument());
        if (file != null) {
            DaemonCodeAnalyzer.getInstance(myProject).setHighlightingEnabled(file, false);
            myTextFile = file;
        }
    }

    /**
     * The analyzer keeps the disabled files until they are enabled again.
     */
    private void forgetTextFile() {
        PsiFile file = myTextFile;
        myTextFile = null;
        if (file != null && myProject != null && !myProject.isDisposed()) {
            DaemonCodeAnalyzer.getInstance(myProject).setHighlightingEnabled(file, true);
        }
    }

    @Override
    public void dispose() {
        forgetTextFile();
    }

    private void rememberVariables(TemplateImpl template) {
        for (Variable variable : template.getVariables()) {
            myKnownVariables.put(variable.getName(), variable);
        }
    }

    @RequiredUIAccess
    private void setText(TemplateImpl template, String text) {
        List<Variable> variables = LiveTemplateVariables.update(text, template.getVariables(), myKnownVariables);
        template.setString(text);
        LiveTemplateVariables.set(template, variables);
        rememberVariables(template);
        updateVariablesButton();
    }

    @RequiredUIAccess
    private void updateVariablesButton() {
        LiveTemplateDraft draft = myDraft;
        myVariablesButton.setEnabled(draft != null && !LiveTemplateVariables.parse(draft.getTemplate().getString()).isEmpty());
    }

    @RequiredUIAccess
    private void editVariables() {
        LiveTemplateDraft draft = myDraft;
        if (draft == null) {
            return;
        }

        TemplateImpl shown = draft.getTemplate();
        List<Variable> variables = LiveTemplateVariables.update(shown.getString(), shown.getVariables(), myKnownVariables);
        LiveTemplateVariablesDescriptor descriptor =
            new LiveTemplateVariablesDescriptor(variables, LiveTemplateContexts.getEnabled(shown));
        showDialog(descriptor, draft, () -> {
            change(template -> {
                template.setString(LiveTemplateVariables.rename(template.getString(), descriptor.getNewNames()));
                LiveTemplateVariables.set(template, descriptor.getVariables());
            });
            show(draft);
        });
    }

    @RequiredUIAccess
    private void editContexts() {
        LiveTemplateDraft draft = myDraft;
        if (draft == null) {
            return;
        }

        LiveTemplateContexts.Descriptor descriptor = new LiveTemplateContexts.Descriptor(draft.getTemplate());
        showDialog(descriptor, draft, () -> {
            change(descriptor::applyTo);
            // the document and the colors come from the context
            show(draft);
        });
    }

    @RequiredUIAccess
    private void showDialog(DialogDescriptor descriptor, LiveTemplateDraft draft, @RequiredUIAccess Runnable onOk) {
        myDialogService.build(myLayout, descriptor).showAsync().whenComplete((value, error) -> {
            if (error == null && myDraft == draft) {
                onOk.run();
            }
        });
    }

    @RequiredUIAccess
    private void updateContexts() {
        LiveTemplateDraft draft = myDraft;
        if (draft == null) {
            return;
        }

        TemplateImpl template = draft.getTemplate();
        String contexts = LiveTemplateContexts.describe(template);
        if (!contexts.isEmpty()) {
            myContextLabel.setText(CodeInsightLocalize.dialogEditTemplateApplicableInContexts(contexts));
            myContextLabel.setForegroundColor(null);
        }
        else if (draft.getStored() != null) {
            myContextLabel.setText(CodeInsightLocalize.dialogEditTemplateNoApplicableContexts());
            myContextLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);
        }
        else {
            myContextLabel.setText(CodeInsightLocalize.dialogEditTemplateNoApplicableContextsYet());
            myContextLabel.setForegroundColor(ComponentColors.ERROR_FOREGROUND);
        }
        LocalizeValue linkText = contexts.isEmpty()
            ? CodeInsightLocalize.linkLiveTemplateDefineContext()
            : CodeInsightLocalize.linkLiveTemplateChangeContext();
        myContextLink.setText(linkText);
        myExpandBox.setEnabled(LiveTemplateContexts.isExpandableFromEditor(template));
    }
}
