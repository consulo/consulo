/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.fileTemplate.impl.internal.setting;

import consulo.fileTemplate.impl.internal.FileTemplateManagerImpl;
import consulo.codeEditor.EditorEx;
import consulo.codeEditor.EditorFactory;
import consulo.codeEditor.EditorSettings;
import consulo.configurable.Settings;
import consulo.dataContext.DataManager;
import consulo.document.Document;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.impl.internal.FileTemplateBase;
import consulo.fileTemplate.impl.internal.FileTemplateStreamProvider;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.file.FileTypeManager;
import consulo.language.plain.PlainTextFileType;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.HtmlView;
import consulo.ui.Hyperlink;
import consulo.ui.Label;
import consulo.ui.PseudoComponent;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.StringUtil;
import consulo.util.lang.xml.XmlStringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.UnknownFileType;
import org.jspecify.annotations.Nullable;

import java.io.IOException;

/**
 * The name, the text and the options of one template. Changes go to the shown draft at once.
 *
 * @author MYakovlev
 */
final class FileTemplateEditorPanel implements PseudoComponent {
    private static final Logger LOG = Logger.getInstance(FileTemplateEditorPanel.class);

    private static final int EDITOR_PROPORTION = 65;
    private static final int EXTENSION_LENGTH = 8;
    private static final String FILE_TYPES_PAGE = "preferences.fileType";
    private static final String VELOCITY_URL = "https://velocity.apache.org/engine/devel/user-guide.html";

    private final Project myProject;
    private final Runnable myChangeListener;

    private final TextBox myNameBox = TextBox.create();
    private final TextBox myExtensionBox = TextBox.create();
    private final Component myNameForm;
    private final Label myUnknownTypeLabel = Label.create();
    private final HorizontalLayout myUnknownTypeRow = HorizontalLayout.create(Space.MEDIUM);
    private final EditorBox myTextBox;
    private final CheckBox myReformatBox = CheckBox.create(IdeLocalize.checkboxReformatAccordingToStyle());
    private final CheckBox myLiveTemplatesBox = CheckBox.create(IdeLocalize.checkboxEnableLiveTemplates());
    private final HtmlView myDescriptionView = HtmlView.create();
    private final DockLayout myLayout = DockLayout.create(Space.MEDIUM);

    private @Nullable FileTemplateDraft myDraft;
    private boolean myUpdating;

    /**
     * @param changeListener called after a change of the shown draft
     */
    @RequiredUIAccess
    FileTemplateEditorPanel(
        Project project,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        @RequiredUIAccess Runnable changeListener
    ) {
        myProject = project;
        myChangeListener = changeListener;

        myExtensionBox.setVisibleLength(EXTENSION_LENGTH);
        Label extensionLabel = Label.create(IdeLocalize.labelExtension());
        extensionLabel.setTarget(myExtensionBox);
        HorizontalLayout extensionRow = HorizontalLayout.create(Space.MEDIUM);
        extensionRow.add(extensionLabel);
        extensionRow.add(myExtensionBox);
        DockLayout nameRow = DockLayout.create(Space.MEDIUM);
        nameRow.center(myNameBox);
        nameRow.right(extensionRow);
        myNameForm = FormBuilder.create().addLabeled(IdeLocalize.labelName(), nameRow).build();

        myUnknownTypeLabel.setImage(PlatformIconGroup.generalWarning());
        myUnknownTypeRow.add(myUnknownTypeLabel);
        myUnknownTypeRow.add(Hyperlink.create(IdeLocalize.fileTemplatesOpenFileTypes(), event -> openFileTypes()));

        VerticalLayout top = VerticalLayout.create(Space.SMALL);
        top.add(myNameForm);
        top.add(myUnknownTypeRow);

        myTextBox = editorBoxBuilderFactory.create(project)
            .document(EditorFactory.getInstance().createDocument(""))
            .fileType(PlainTextFileType.INSTANCE)
            .multiline()
            .editorFont()
            .customize(this::customizeEditor)
            .build();

        HorizontalLayout options = HorizontalLayout.create(Space.X_LARGE);
        options.add(myReformatBox);
        options.add(myLiveTemplatesBox);

        DockLayout text = DockLayout.create(Space.SMALL);
        text.center(myTextBox);
        text.bottom(options);

        TwoComponentSplitLayout sections = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
        sections.setFirstComponent(text);
        sections.setSecondComponent(LabeledLayout.create(IdeLocalize.labelDescription(), myDescriptionView));
        sections.setProportion(EDITOR_PROPORTION);

        myLayout.top(top);
        myLayout.center(sections);

        myNameBox.addValueListener(event -> change(template -> template.setName(StringUtil.notNullize(event.getValue()).trim())));
        myExtensionBox.addValueListener(event -> {
            change(template -> template.setExtension(StringUtil.notNullize(event.getValue()).trim()));
            updateHighlighter();
            updateUnknownType();
        });
        myTextBox.addValueListener(event -> change(template -> template.setText(StringUtil.notNullize(event.getValue()))));
        myReformatBox.addValueListener(event -> change(template -> template.setReformatCode(myReformatBox.getValueOrError())));
        myLiveTemplatesBox.addValueListener(
            event -> change(template -> template.setLiveTemplateEnabled(myLiveTemplatesBox.getValueOrError()))
        );

        myLayout.setVisible(false);
    }

    @Override
    @RequiredUIAccess
    public Component getComponent() {
        return myLayout;
    }

    private interface Change {
        void apply(FileTemplateBase template);
    }

    @RequiredUIAccess
    private void change(Change change) {
        FileTemplateDraft draft = myDraft;
        if (draft == null || myUpdating) {
            return;
        }

        change.apply(draft.getTemplate());
        myChangeListener.run();
    }

    @Nullable FileTemplateDraft getDraft() {
        return myDraft;
    }

    /**
     * Shows the draft, also when it is shown already and was changed from outside.
     *
     * @param category {@code null} when the template is edited alone
     */
    @RequiredUIAccess
    void show(@Nullable FileTemplateDraft draft, @Nullable FileTemplateCategory category) {
        myDraft = draft;
        myLayout.setVisible(draft != null);
        if (draft == null) {
            return;
        }

        FileTemplateBase template = draft.getTemplate();
        myUpdating = true;
        try {
            myNameBox.setValue(template.getName());
            myExtensionBox.setValue(template.getExtension());
            myNameBox.setEditable(draft.isRenamable());
            myExtensionBox.setEditable(draft.isRenamable());
            myNameForm.setVisible(category != null && !category.isInternal(template.getName()) || draft.isRenamable());

            myReformatBox.setValue(template.isReformatCode());
            // the other ones are inserted into a text which is formatted anyway
            myReformatBox.setEnabled(category == null || category == FileTemplateCategory.TEMPLATES);
            myLiveTemplatesBox.setValue(template.isLiveTemplateEnabled());

            showText(template);
        }
        finally {
            myUpdating = false;
        }

        updateUnknownType();
        myDescriptionView.render(new HtmlView.RenderData(createDescription(template, category)));
    }

    @RequiredUIAccess
    void focusName() {
        myNameBox.focus();
        myNameBox.selectAll();
    }

    /**
     * The document of the last template is not changed, so its undo does not bring the text of another one.
     */
    @RequiredUIAccess
    private void showText(FileTemplateBase template) {
        FileType fileType = FileTemplateHighlighting.getTemplateFileType();
        Document document = null;
        if (fileType != UnknownFileType.INSTANCE) {
            PsiFile file = PsiFileFactory.getInstance(myProject)
                .createFileFromText(template.getName() + ".txt.ft", fileType, template.getText(), 0, true);
            file.getViewProvider().putUserData(
                FileTemplateManager.DEFAULT_TEMPLATE_PROPERTIES,
                FileTemplateManager.getInstance(myProject).getDefaultProperties()
            );
            document = PsiDocumentManager.getInstance(myProject).getDocument(file);
        }

        if (document == null) {
            myTextBox.setDocument(EditorFactory.getInstance().createDocument(template.getText()), PlainTextFileType.INSTANCE);
        }
        else {
            myTextBox.setDocument(document, fileType);
        }
    }

    private void customizeEditor(EditorEx editor) {
        EditorSettings settings = editor.getSettings();
        settings.setAdditionalColumnsCount(3);
        settings.setAdditionalLinesCount(3);

        editor.setHorizontalScrollbarVisible(true);
        editor.setVerticalScrollbarVisible(true);
        editor.getCaretModel().moveToOffset(0);

        setHighlighter(editor);
    }

    private void updateHighlighter() {
        if (myTextBox.getEditor() instanceof EditorEx editor) {
            setHighlighter(editor);
        }
    }

    private void setHighlighter(EditorEx editor) {
        FileTemplateDraft draft = myDraft;
        if (draft != null) {
            editor.setHighlighter(FileTemplateHighlighting.createHighlighter(myProject, draft.getTemplate().getExtension()));
        }
    }

    /**
     * No file can be created from a template whose extension belongs to no file type.
     */
    @RequiredUIAccess
    private void updateUnknownType() {
        FileTemplateDraft draft = myDraft;
        String extension = draft == null || !draft.isRenamable() ? "" : draft.getTemplate().getExtension();
        boolean unknown = !extension.isEmpty()
            && FileTypeManager.getInstance().getFileTypeByExtension(extension) == UnknownFileType.INSTANCE;
        if (unknown) {
            myUnknownTypeLabel.setText(IdeLocalize.fileTemplatesUnknownFileType(extension));
        }
        myUnknownTypeRow.setVisible(unknown);
    }

    @RequiredUIAccess
    private void openFileTypes() {
        Settings settings = DataManager.getInstance().getDataContext(myLayout).getData(Settings.KEY);
        if (settings != null) {
            settings.select(FILE_TYPES_PAGE);
        }
    }

    private String createDescription(FileTemplateBase template, @Nullable FileTemplateCategory category) {
        String description = template.getDescription();
        FileTemplateStreamProvider defaultDescription = description.isEmpty() ? getDefaultDescription(category) : null;
        if (defaultDescription != null) {
            try {
                description = defaultDescription.loadText();
            }
            catch (IOException e) {
                LOG.error(e);
            }
        }

        // there may be a comment before the document
        int start = description.indexOf("<html>");
        String body = XmlStringUtil.stripHtml(description.substring(Math.max(start, 0)).trim()).trim();
        body = XmlStringUtil.stripHtml(body);
        return "<html><body>" + body + "<hr>" + IdeLocalize.fileTemplatesVelocityNote(VELOCITY_URL) + "</body></html>";
    }

    private @Nullable FileTemplateStreamProvider getDefaultDescription(@Nullable FileTemplateCategory category) {
        FileTemplateManagerImpl manager = FileTemplateManagerImpl.getInstanceImpl(myProject);
        if (category == FileTemplateCategory.TEMPLATES) {
            return manager.getDefaultTemplateDescription();
        }
        return category == FileTemplateCategory.INCLUDES ? manager.getDefaultIncludeDescription() : null;
    }
}
