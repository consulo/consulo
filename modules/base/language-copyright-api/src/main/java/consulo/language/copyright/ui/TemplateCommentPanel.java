/*
 * Copyright 2000-2011 JetBrains s.r.o.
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

package consulo.language.copyright.ui;

import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.disposer.Disposable;
import consulo.language.Commenter;
import consulo.language.copyright.UpdateCopyrightsProvider;
import consulo.language.copyright.config.CopyrightFileConfig;
import consulo.language.copyright.config.CopyrightFileConfigManager;
import consulo.language.copyright.config.CopyrightManager;
import consulo.language.copyright.config.CopyrightProfile;
import consulo.language.copyright.internal.CopyrightEditorUtil;
import consulo.language.copyright.internal.CopyrightGenerator;
import consulo.language.copyright.internal.TemplateCopyrightCommenter;
import consulo.language.copyright.localize.LanguageCopyrightLocalize;
import consulo.language.copyright.util.EntityUtil;
import consulo.language.copyright.util.FileTypeUtil;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.file.LanguageFileType;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.IntBox;
import consulo.ui.Label;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.TextBox;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Options of the copyright comment: the common ones when there is no file type, else the ones of the file type, which may follow the
 * options of the parent.
 */
public class TemplateCommentPanel implements SearchableConfigurable, Configurable.NoScroll {
    private static final Logger LOG = Logger.getInstance(TemplateCommentPanel.class);

    private final Project myProject;
    private final CopyrightManager myManager;
    private final @Nullable TemplateCommentPanel myParentPanel;
    private final @Nullable FileType myFileType;

    private final boolean myAllowBlock;
    private final boolean myAllowSeparator;
    private final @Nullable Commenter myCommenter;

    private final List<TemplateOptionsPanelListener> myListeners = new ArrayList<>();

    private @Nullable UI myUI;

    public TemplateCommentPanel(FileType fileType, @Nullable TemplateCommentPanel parentPanel, Project project) {
        this(
            project,
            fileType,
            parentPanel,
            FileTypeUtil.hasBlockComment(fileType),
            UpdateCopyrightsProvider.forFileType(fileType).isAllowSeparator(),
            FileTypeUtil.getCommenter(fileType)
        );
    }

    /**
     * The common options, which the ones of the file types follow by default.
     */
    public TemplateCommentPanel(Project project) {
        this(project, null, null, true, true, TemplateCopyrightCommenter.INSTANCE);
    }

    private TemplateCommentPanel(
        Project project,
        @Nullable FileType fileType,
        @Nullable TemplateCommentPanel parentPanel,
        boolean allowBlock,
        boolean allowSeparator,
        @Nullable Commenter commenter
    ) {
        myProject = project;
        myManager = CopyrightManager.getInstance(project);
        myFileType = fileType;
        myParentPanel = parentPanel;
        myAllowBlock = allowBlock;
        myAllowSeparator = allowSeparator;
        myCommenter = commenter;

        if (parentPanel != null) {
            parentPanel.addOptionChangeListener(() -> {
                UI ui = myUI;
                if (ui != null) {
                    ui.update();
                }
            });
        }
    }

    /**
     * Names of the places of a file the comment can be put at, in the order of {@link CopyrightFileConfig#getFileLocation()}, which counts
     * from one. Empty if there is nothing to choose from.
     */
    protected List<LocalizeValue> getLocationsInFile() {
        return List.of();
    }

    /**
     * The options as they are edited, or the stored ones while the page is not shown.
     */
    @RequiredUIAccess
    public CopyrightFileConfig getOptions() {
        UI ui = myUI;
        return ui == null ? getStoredOptions() : ui.getOptions();
    }

    private CopyrightFileConfig getStoredOptions() {
        CopyrightFileConfigManager configManager = myManager.getCopyrightFileConfigManager();
        return myFileType == null ? configManager.getTemplateOptions() : configManager.getOptions(myFileType);
    }

    public void addOptionChangeListener(TemplateOptionsPanelListener listener) {
        myListeners.add(listener);
    }

    @Override
    public LocalizeValue getDisplayName() {
        if (myFileType == null) {
            return LanguageCopyrightLocalize.configurableCopyrightformattingconfigurableDisplayName();
        }
        if (myFileType instanceof LanguageFileType languageFileType) {
            return languageFileType.getLanguage().getDisplayName();
        }
        return myFileType.getDisplayName();
    }

    @Override
    public String getHelpTopic() {
        return "copyright.filetypes";
    }

    @Override
    public String getId() {
        return getHelpTopic() + "." + (myFileType == null ? CopyrightFileConfigManager.LANG_TEMPLATE : myFileType.getId());
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = new UI();
        myUI = ui;
        ui.setOptions(getStoredOptions());
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && !getStoredOptions().equals(ui.getOptions());
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        CopyrightFileConfigManager configManager = myManager.getCopyrightFileConfigManager();
        if (myFileType == null) {
            configManager.setTemplateOptions(ui.getOptions());
        }
        else {
            configManager.setOptions(myFileType, ui.getOptions());
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.setOptions(getStoredOptions());
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }

    private class UI {
        private final RadioGroup<Integer> myOverrideGroup = RadioGroup.create();

        private final RadioGroup<Boolean> myBlockGroup = RadioGroup.create();
        private final RadioButton myBlockButton;
        private final RadioButton myLineButton;
        private final CheckBox myPrefixLinesBox;

        private final CheckBox mySeparatorBeforeBox;
        private final Label myLengthBeforeLabel;
        private final IntBox myLengthBeforeBox;
        private final CheckBox mySeparatorAfterBox;
        private final Label myLengthAfterLabel;
        private final IntBox myLengthAfterBox;
        private final Label myFillerLabel;
        private final TextBox myFillerBox;
        private final CheckBox myBoxBox;
        private final CheckBox myAddBlankBox;

        private final RadioGroup<Boolean> myRelativeBeforeGroup = RadioGroup.create();
        private final List<RadioButton> myRelativeLocationButtons;

        private final RadioGroup<Integer> myFileLocationGroup = RadioGroup.create();
        private final List<RadioButton> myFileLocationButtons = new ArrayList<>();

        private final EditorBox myPreviewBox;
        private final DockLayout myRootLayout;

        private boolean myUpdating;

        @RequiredUIAccess
        private UI() {
            VerticalLayout commentTypeLayout = VerticalLayout.create();
            myBlockButton = myBlockGroup.newButton(LanguageCopyrightLocalize.settingsCopyrightFormattingUseBlockComment(), true);
            commentTypeLayout.add(myBlockButton);
            myPrefixLinesBox = CheckBox.create(LanguageCopyrightLocalize.settingsCopyrightFormattingPrefixEachLine());
            HorizontalLayout prefixLinesLayout = HorizontalLayout.create();
            prefixLinesLayout.add(myPrefixLinesBox);
            prefixLinesLayout.paddingBuilder().leftSet(Space.LARGE).apply();
            commentTypeLayout.add(prefixLinesLayout);
            myLineButton = myBlockGroup.newButton(LanguageCopyrightLocalize.settingsCopyrightFormattingUseLineComment(), false);
            commentTypeLayout.add(myLineButton);

            VerticalLayout relativeLocationLayout = VerticalLayout.create();
            myRelativeLocationButtons = List.of(
                myRelativeBeforeGroup.newButton(LanguageCopyrightLocalize.settingsCopyrightFormattingBeforeOtherComments(), true),
                myRelativeBeforeGroup.newButton(LanguageCopyrightLocalize.settingsCopyrightFormattingAfterOtherComments(), false)
            );
            myRelativeLocationButtons.forEach(relativeLocationLayout::add);

            mySeparatorBeforeBox = CheckBox.create(LanguageCopyrightLocalize.settingsCopyrightFormattingSeparatorBefore());
            myLengthBeforeLabel = Label.create(LanguageCopyrightLocalize.settingsCopyrightFormattingLength());
            myLengthBeforeBox = createLengthBox();
            mySeparatorAfterBox = CheckBox.create(LanguageCopyrightLocalize.settingsCopyrightFormattingSeparatorAfter());
            myLengthAfterLabel = Label.create(LanguageCopyrightLocalize.settingsCopyrightFormattingLength());
            myLengthAfterBox = createLengthBox();
            myFillerLabel = Label.create(LanguageCopyrightLocalize.settingsCopyrightFormattingSeparator());
            myFillerBox = TextBox.create();
            myFillerBox.setVisibleLength(5);
            myBoxBox = CheckBox.create(LanguageCopyrightLocalize.settingsCopyrightFormattingBox());
            myAddBlankBox = CheckBox.create(LanguageCopyrightLocalize.settingsCopyrightFormattingAddBlankLineAfter());

            VerticalLayout bordersLayout = VerticalLayout.create();
            bordersLayout.add(createSidedRow(mySeparatorBeforeBox, createPair(myLengthBeforeLabel, myLengthBeforeBox)));
            bordersLayout.add(createSidedRow(mySeparatorAfterBox, createPair(myLengthAfterLabel, myLengthAfterBox)));
            bordersLayout.add(createSidedRow(myFillerLabel, myFillerBox));
            bordersLayout.add(myBoxBox);
            bordersLayout.add(myAddBlankBox);

            VerticalLayout leftColumn = VerticalLayout.create(Space.LARGE);
            leftColumn.add(LabeledLayout.create(LanguageCopyrightLocalize.settingsCopyrightFormattingCommentType(), commentTypeLayout));
            leftColumn.add(LabeledLayout.create(LanguageCopyrightLocalize.settingsCopyrightFormattingRelativeLocation(), relativeLocationLayout));

            VerticalLayout rightColumn = VerticalLayout.create(Space.LARGE);
            rightColumn.add(LabeledLayout.create(LanguageCopyrightLocalize.settingsCopyrightFormattingBorders(), bordersLayout));

            List<LocalizeValue> locations = getLocationsInFile();
            if (!locations.isEmpty()) {
                VerticalLayout locationsLayout = VerticalLayout.create();
                for (int i = 0; i < locations.size(); i++) {
                    RadioButton button = myFileLocationGroup.newButton(locations.get(i), i + 1);
                    myFileLocationButtons.add(button);
                    locationsLayout.add(button);
                }
                rightColumn.add(LabeledLayout.create(LanguageCopyrightLocalize.settingsCopyrightFormattingLocationInFile(), locationsLayout));
            }

            DockLayout columns = DockLayout.create(Space.X_LARGE);
            columns.left(leftColumn);
            columns.center(rightColumn);

            VerticalLayout topLayout = VerticalLayout.create(Space.LARGE);
            if (myFileType != null) {
                VerticalLayout overrideLayout = VerticalLayout.create();
                overrideLayout.add(myOverrideGroup.newButton(
                    LanguageCopyrightLocalize.settingsCopyrightFormattingUseDefaultSettings(),
                    CopyrightFileConfig.USE_TEMPLATE
                ));
                overrideLayout.add(myOverrideGroup.newButton(
                    LanguageCopyrightLocalize.settingsCopyrightFormattingUseCustomFormattingOptions(),
                    CopyrightFileConfig.USE_TEXT
                ));
                overrideLayout.add(myOverrideGroup.newButton(
                    LanguageCopyrightLocalize.settingsCopyrightFormattingNoCopyright(),
                    CopyrightFileConfig.NO_COPYRIGHT
                ));
                topLayout.add(overrideLayout);
            }
            topLayout.add(columns);

            myPreviewBox = myProject.getApplication().getInstance(EditorBoxBuilderFactory.class).create(myProject)
                .fileType(myFileType == null ? PlainTextFileType.INSTANCE : myFileType)
                .viewer()
                .multiline()
                .editorFont()
                .customize(CopyrightEditorUtil::setupEditor)
                .build();

            myRootLayout = DockLayout.create(Space.LARGE);
            myRootLayout.top(topLayout);
            myRootLayout.center(myPreviewBox);

            myOverrideGroup.addValueListener(value -> optionsChanged());
            myBlockGroup.addValueListener(value -> optionsChanged());
            myRelativeBeforeGroup.addValueListener(value -> optionsChanged());
            myFileLocationGroup.addValueListener(value -> optionsChanged());
            myPrefixLinesBox.addValueListener(event -> optionsChanged());
            mySeparatorBeforeBox.addValueListener(event -> optionsChanged());
            mySeparatorAfterBox.addValueListener(event -> optionsChanged());
            myLengthBeforeBox.addValueListener(event -> optionsChanged());
            myLengthAfterBox.addValueListener(event -> optionsChanged());
            myFillerBox.addValueListener(event -> optionsChanged());
            myBoxBox.addValueListener(event -> optionsChanged());
            myAddBlankBox.addValueListener(event -> optionsChanged());
        }

        @RequiredUIAccess
        private static IntBox createLengthBox() {
            IntBox box = IntBox.create(CopyrightFileConfig.DEFAULT_SETTINGS_HOLDER.getLenBefore());
            box.setRange(CopyrightFileConfig.MIN_SEPARATOR_LENGTH, CopyrightFileConfig.MAX_SEPARATOR_LENGTH);
            return box;
        }

        @RequiredUIAccess
        private static Component createPair(Label label, Component component) {
            HorizontalLayout layout = HorizontalLayout.create(Space.MEDIUM);
            layout.add(label);
            layout.add(component);
            return layout;
        }

        @RequiredUIAccess
        private static Component createSidedRow(Component left, Component right) {
            DockLayout row = DockLayout.create(Space.LARGE);
            row.left(left);
            row.right(right);
            return row;
        }

        private int getOverrideChoice() {
            Integer choice = myOverrideGroup.getValue();
            return choice == null ? CopyrightFileConfig.USE_TEMPLATE : choice;
        }

        private CopyrightFileConfig getOptions() {
            // If this is a fully custom comment we should really ensure there are no blank lines in the comments outside
            // of a block comment. If there are any blank lines the replacement logic will fall apart.
            CopyrightFileConfig options = myFileType == null
                ? new CopyrightFileConfig()
                : UpdateCopyrightsProvider.forFileType(myFileType).createDefaultOptions();

            options.setBlock(Boolean.TRUE.equals(myBlockGroup.getValue()));
            options.setPrefixLines(!myAllowBlock || myPrefixLinesBox.getValueOrError());
            options.setSeparateBefore(mySeparatorBeforeBox.getValueOrError());
            options.setSeparateAfter(mySeparatorAfterBox.getValueOrError());

            Integer lengthBefore = myLengthBeforeBox.getValue();
            if (lengthBefore != null) {
                options.setLenBefore(lengthBefore);
            }
            Integer lengthAfter = myLengthAfterBox.getValue();
            if (lengthAfter != null) {
                options.setLenAfter(lengthAfter);
            }

            options.setBox(myBoxBox.getValueOrError());

            String filler = myFillerBox.getValue();
            options.setFiller(StringUtil.isEmpty(filler) ? CopyrightFileConfig.DEFAULT_FILLER : filler);

            options.setFileTypeOverride(getOverrideChoice());
            options.setRelativeBefore(Boolean.TRUE.equals(myRelativeBeforeGroup.getValue()));
            options.setAddBlankAfter(myAddBlankBox.getValueOrError());

            Integer fileLocation = myFileLocationGroup.getValue();
            if (fileLocation != null) {
                options.setFileLocation(fileLocation);
            }
            return options;
        }

        @RequiredUIAccess
        private void setOptions(CopyrightFileConfig options) {
            myUpdating = true;
            try {
                myOverrideGroup.setValue(options.getFileTypeOverride());
                myBlockGroup.setValue(options.isBlock());
                myPrefixLinesBox.setValue(!myAllowBlock || options.isPrefixLines());
                mySeparatorBeforeBox.setValue(options.isSeparateBefore());
                mySeparatorAfterBox.setValue(options.isSeparateAfter());
                myLengthBeforeBox.setValue(options.getLenBefore());
                myLengthAfterBox.setValue(options.getLenAfter());
                myFillerBox.setValue(CopyrightFileConfig.DEFAULT_FILLER.equals(options.getFiller()) ? "" : options.getFiller());
                myBoxBox.setValue(options.isBox());
                myRelativeBeforeGroup.setValue(options.isRelativeBefore());
                myAddBlankBox.setValue(options.isAddBlankAfter());
                if (!myFileLocationButtons.isEmpty()) {
                    myFileLocationGroup.setValue(Math.clamp(options.getFileLocation(), 1, myFileLocationButtons.size()));
                }
            }
            finally {
                myUpdating = false;
            }
            optionsChanged();
        }

        @RequiredUIAccess
        private void optionsChanged() {
            if (myUpdating) {
                return;
            }

            update();
            for (TemplateOptionsPanelListener listener : myListeners) {
                listener.optionChanged();
            }
        }

        @RequiredUIAccess
        private void update() {
            int choice = getOverrideChoice();
            boolean followsParent = choice == CopyrightFileConfig.USE_TEMPLATE && myParentPanel != null;
            boolean enabled = choice != CopyrightFileConfig.NO_COPYRIGHT && !followsParent;

            boolean separateBefore = mySeparatorBeforeBox.getValueOrError();
            boolean separateAfter = mySeparatorAfterBox.getValueOrError();
            boolean sameLength = StringUtil.equals(
                String.valueOf(myLengthBeforeBox.getValue()),
                String.valueOf(myLengthAfterBox.getValue())
            );

            myBlockButton.setEnabled(enabled);
            myLineButton.setEnabled(enabled);
            myPrefixLinesBox.setEnabled(enabled && myAllowBlock && Boolean.TRUE.equals(myBlockGroup.getValue()));
            mySeparatorBeforeBox.setEnabled(enabled);
            myLengthBeforeLabel.setEnabled(enabled && separateBefore);
            myLengthBeforeBox.setEnabled(enabled && separateBefore);
            mySeparatorAfterBox.setEnabled(enabled);
            myLengthAfterLabel.setEnabled(enabled && separateAfter);
            myLengthAfterBox.setEnabled(enabled && separateAfter);
            myFillerLabel.setEnabled(enabled && (separateBefore || separateAfter));
            myFillerBox.setEnabled(enabled && (separateBefore || separateAfter));
            myBoxBox.setEnabled(enabled && separateBefore && separateAfter && sameLength);
            myAddBlankBox.setEnabled(enabled);
            for (RadioButton button : myRelativeLocationButtons) {
                button.setEnabled(enabled);
            }
            for (RadioButton button : myFileLocationButtons) {
                button.setEnabled(choice != CopyrightFileConfig.NO_COPYRIGHT);
            }

            showPreview(
                choice == CopyrightFileConfig.NO_COPYRIGHT ? null : followsParent ? myParentPanel.getOptions() : getOptions()
            );
        }

        @RequiredUIAccess
        private void showPreview(@Nullable CopyrightFileConfig options) {
            if (options == null) {
                myPreviewBox.setValue("");
                return;
            }

            String text;
            try {
                text = CopyrightGenerator.getInstance(myProject)
                    .generate(null, null, EntityUtil.decode(CopyrightProfile.DEFAULT_COPYRIGHT_NOTICE));
            }
            catch (Exception e) {
                LOG.warn(e);
                text = "";
            }
            myPreviewBox.setValue(FileTypeUtil.buildComment(myCommenter, myAllowSeparator, text, options));
        }
    }
}
