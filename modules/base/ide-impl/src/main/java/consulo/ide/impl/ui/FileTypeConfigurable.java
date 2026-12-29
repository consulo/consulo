/*
 * Copyright 2013-2021 consulo.io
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
package consulo.ide.impl.ui;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.WriteAction;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.ide.impl.idea.openapi.fileTypes.impl.FileTypePatternDialogDescriptor;
import consulo.language.file.FileTypeManager;
import consulo.language.impl.internal.fileType.AbstractFileType;
import consulo.language.impl.internal.fileType.FileTypeManagerImpl;
import consulo.language.impl.internal.fileType.UserFileType;
import consulo.language.impl.internal.template.TemplateDataLanguagePatterns;
import consulo.language.internal.custom.SyntaxTable;
import consulo.language.Language;
import consulo.localize.LocalizeValue;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.Component;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogService;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.RemoveAction;
import consulo.ui.ex.toolbar.ToolbarAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilder;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TabbedLayout;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.ListBox;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.MessageButtonRole;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.TextItemPresentation;
import consulo.ui.UIAccess;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.fileType.FileNameMatcher;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.localize.FileTypeLocalize;
import consulo.virtualFileSystem.fileType.UnknownFileType;
import consulo.virtualFileSystem.internal.FileTypeAssocTable;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author VISTALL
 * @since 04/12/2021
 */
@ExtensionImpl
public class FileTypeConfigurable implements SearchableConfigurable, Configurable.NoScroll, Configurable.NoMargin, ApplicationConfigurable {
    private class UI {
        private final MutableFlatDataModel<FileType> myFileTypes = FlatDataModel.of(List.of());
        private final ListBox<FileType> myFileTypesBox;
        private final MutableFlatDataModel<String> myPatterns = FlatDataModel.of(List.of());
        private final ListBox<String> myPatternsBox;
        private final MutableFlatDataModel<String> myIgnoredPatterns = FlatDataModel.of(List.of());
        private final ListBox<String> myIgnoredPatternsBox;
        private final TabbedLayout myRootLayout;

        // the types and patterns as they are edited
        private Set<FileType> myEditedTypes = new HashSet<>();
        private final Map<UserFileType, UserFileType> myOriginalToEdited = new HashMap<>();
        private FileTypeAssocTable<FileType> myEditedPatterns;
        private FileTypeAssocTable<Language> myEditedTemplateLanguages;

        @RequiredUIAccess
        private UI() {
            myEditedPatterns = myManager.getExtensionMap().copy();
            myEditedTemplateLanguages = TemplateDataLanguagePatterns.getInstance().getAssocTable();

            myFileTypesBox = ListBox.create(myFileTypes);
            myFileTypesBox.setRenderer((presentation, item) -> renderFileType(presentation, item.getValue()));
            // a type is found by its patterns too
            myFileTypesBox.setSpeedSearchConverter(type -> getPresentableName(type) + " " + StringUtil.join(getPatterns(type), " "));
            myFileTypesBox.addValueListener(event -> updatePatterns(null));
            myFileTypesBox.addDoubleClickListener(event -> {
                FileType type = myFileTypesBox.getValue();
                if (type != null) {
                    editFileType(type);
                }
            });

            myPatternsBox = ListBox.create(myPatterns);
            myPatternsBox.addDoubleClickListener(event -> {
                String pattern = myPatternsBox.getValue();
                if (pattern != null) {
                    editPattern(pattern);
                }
            });

            myIgnoredPatternsBox = ListBox.create(myIgnoredPatterns);

            TwoComponentSplitLayout typesLayout = TwoComponentSplitLayout.create(SplitLayoutPosition.HORIZONTAL);
            typesLayout.setFirstComponent(
                decorate(myFileTypesBox, new AddFileTypeAction(), new RemoveFileTypeAction(), new EditFileTypeAction()).build()
            );
            typesLayout.setSecondComponent(LabeledLayout.create(
                FileTypeLocalize.filetypeRegisteredPatternsGroup(),
                decorate(myPatternsBox, new AddPatternAction(), new RemovePatternAction(), new EditPatternAction()).build(),
                LabeledLayoutStyle.NO_INDENT
            ));
            typesLayout.setProportion(50);

            myRootLayout = TabbedLayout.create();
            myRootLayout.addTab(FileTypeLocalize.filetypesRecognizedGroup(), typesLayout);
            myRootLayout.addTab(
                FileTypeLocalize.filetypeIgnoredPatternsGroup(),
                decorate(myIgnoredPatternsBox, new AddIgnoredPatternAction(), new RemoveIgnoredPatternAction())
                    .disableAction(EditAction.class)
                    .build()
            );
        }

        @SafeVarargs
        private static <E> ToolbarDecoratorBuilder<E> decorate(ListBox<E> listBox, ToolbarAction<E>... actions) {
            ToolbarDecoratorBuilder<E> builder = ToolbarDecoratorBuilderFactory.getInstance().create(listBox);
            for (ToolbarAction<E> action : actions) {
                builder.addOrReplaceAction(action);
            }
            return builder.disableAction(UpMoveAction.class).disableAction(DownMoveAction.class);
        }

        private void renderFileType(TextItemPresentation presentation, @Nullable FileType type) {
            if (type == null) {
                return;
            }

            presentation.withIcon(type.getIcon());
            String name = getPresentableName(type);
            for (FileType other : myFileTypes) {
                if (other != type && getPresentableName(other).equals(name)) {
                    name += " (" + type.getId() + ")";
                    break;
                }
            }
            presentation.append(name);
        }

        private static String getPresentableName(FileType type) {
            return StringUtil.capitalizeWords(type.getDescription().get().replaceAll("(?i)\\s*file(?:s)?$", ""), true);
        }

        private List<String> getPatterns(FileType type) {
            List<String> patterns = new ArrayList<>();
            for (FileNameMatcher matcher : myEditedPatterns.getAssociations(type)) {
                patterns.add(matcher.getPresentableString());
            }
            Collections.sort(patterns);
            return patterns;
        }

        @RequiredUIAccess
        private void reset() {
            myEditedPatterns = myManager.getExtensionMap().copy();
            myEditedTemplateLanguages = TemplateDataLanguagePatterns.getInstance().getAssocTable();
            myEditedTypes = new HashSet<>(getModifiableFileTypes());
            myOriginalToEdited.clear();
            updateFileTypes(myFileTypesBox.getValue());
            myIgnoredPatterns.replaceAll(new ArrayList<>(myManager.getIgnoredFiles()));
        }

        /**
         * @param toSelect the type to select, or the first one when it is not there
         */
        @RequiredUIAccess
        private void updateFileTypes(@Nullable FileType toSelect) {
            List<FileType> types = new ArrayList<>(myEditedTypes);
            types.remove(UnknownFileType.INSTANCE);
            types.sort(Comparator.comparing(UI::getPresentableName, String.CASE_INSENSITIVE_ORDER));
            myFileTypes.replaceAll(types);

            if (types.isEmpty()) {
                myPatterns.removeAll();
                return;
            }
            myFileTypesBox.setValueByIndex(Math.max(0, types.indexOf(toSelect)));
            updatePatterns(null);
        }

        @RequiredUIAccess
        private void updatePatterns(@Nullable String toSelect) {
            FileType type = myFileTypesBox.getValue();
            List<String> patterns = type == null ? List.of() : getPatterns(type);
            myPatterns.replaceAll(patterns);
            if (!patterns.isEmpty()) {
                myPatternsBox.setValueByIndex(Math.max(0, patterns.indexOf(toSelect)));
            }
        }

        /**
         * @return the item which takes the selection over when the given one is removed, the next one or the previous one of the last
         */
        private static <T> @Nullable T getNeighbour(FlatDataModel<T> model, T item) {
            int index = model.indexOf(item);
            if (index < 0 || model.getSize() < 2) {
                return null;
            }
            return model.get(index == model.getSize() - 1 ? index - 1 : index + 1);
        }

        private Set<String> getIgnoredPatterns() {
            Set<String> patterns = new LinkedHashSet<>();
            for (String pattern : myIgnoredPatterns) {
                patterns.add(pattern);
            }
            return patterns;
        }

        private boolean isModified() {
            return !getIgnoredPatterns().equals(myManager.getIgnoredFiles())
                || !myEditedPatterns.equals(myManager.getExtensionMap())
                || !myEditedTypes.equals(new HashSet<>(getModifiableFileTypes()))
                || !myOriginalToEdited.isEmpty()
                || !myEditedTemplateLanguages.equals(TemplateDataLanguagePatterns.getInstance().getAssocTable());
        }

        @RequiredUIAccess
        private void apply() {
            for (Map.Entry<UserFileType, UserFileType> entry : myOriginalToEdited.entrySet()) {
                entry.getKey().copyFrom(entry.getValue());
            }
            myOriginalToEdited.clear();

            Set<String> ignoredPatterns = getIgnoredPatterns();
            WriteAction.run(() -> {
                if (!ignoredPatterns.equals(myManager.getIgnoredFiles())) {
                    myManager.setIgnoredFiles(ignoredPatterns);
                }
                myManager.setPatternsTable(myEditedTypes, myEditedPatterns);
                TemplateDataLanguagePatterns.getInstance().setAssocTable(myEditedTemplateLanguages);
            });
        }

        @RequiredUIAccess
        private void showDialog(DialogDescriptor descriptor, @RequiredUIAccess Runnable onOk) {
            Application.get().getInstance(DialogService.class)
                .build(myRootLayout, descriptor)
                .showAsync()
                .whenComplete((value, error) -> {
                    if (error == null) {
                        onOk.run();
                    }
                });
        }

        @RequiredUIAccess
        private void editFileType(FileType type) {
            if (!canBeModified(type)) {
                return;
            }

            UserFileType original = (UserFileType) type;
            UserFileType previous = myOriginalToEdited.get(original);
            UserFileType edited = previous == null ? original.clone() : previous;
            showDialog(
                new CustomFileTypeDialogDescriptor(FileTypeLocalize.filetypeEditExistingTitle(), (AbstractFileType) edited),
                () -> myOriginalToEdited.put(original, edited)
            );
        }

        @RequiredUIAccess
        private void editPattern(@Nullable String pattern) {
            FileType type = myFileTypesBox.getValue();
            if (type == null) {
                return;
            }

            LocalizeValue title =
                pattern == null ? FileTypeLocalize.filetypeEditAddPatternTitle() : FileTypeLocalize.filetypeEditEditPatternTitle();
            Language oldLanguage = pattern == null ? null : myEditedTemplateLanguages.findAssociatedFileType(pattern);
            FileTypePatternDialogDescriptor descriptor = new FileTypePatternDialogDescriptor(title, pattern, type, oldLanguage);
            showDialog(
                descriptor,
                () -> patternEntered(type, title, pattern, oldLanguage, descriptor.getPattern().trim(), descriptor.getTemplateDataLanguage())
            );
        }

        @RequiredUIAccess
        private void patternEntered(
            FileType type,
            LocalizeValue title,
            @Nullable String oldPattern,
            @Nullable Language oldLanguage,
            String newPattern,
            @Nullable Language newLanguage
        ) {
            FileNameMatcher matcher = FileTypeManager.parseFromString(newPattern);
            FileType registeredType = findExistingFileType(matcher);
            if (registeredType == null || registeredType == type) {
                replacePattern(type, oldPattern, oldLanguage, matcher, newLanguage);
                return;
            }

            if (registeredType.isReadOnly()) {
                MessageBoxes.okError(FileTypeLocalize.filetypeEditAddPatternExistsError(registeredType.getDescription()))
                    .title(title)
                    .showAsync(myPatternsBox);
                return;
            }

            MessageBoxBuilder<Boolean> builder = MessageBoxBuilder.create();
            builder.asQuestion();
            builder.title(FileTypeLocalize.filetypeEditAddPatternExistsTitle());
            builder.text(FileTypeLocalize.filetypeEditAddPatternExistsMessage(registeredType.getDescription()));
            builder.button(MessageButtonRole.OK, FileTypeLocalize.filetypeEditAddPatternReassignButton(), true);
            builder.asDefaultButton();
            builder.button(MessageButtonRole.CANCEL, false);
            builder.asExitButton();
            builder.showAsync(myPatternsBox).whenCompleteAsync((reassign, error) -> {
                if (Boolean.TRUE.equals(reassign)) {
                    myEditedPatterns.removeAssociation(matcher, registeredType);
                    if (oldLanguage != null) {
                        myEditedTemplateLanguages.removeAssociation(matcher, oldLanguage);
                    }
                    replacePattern(type, oldPattern, oldLanguage, matcher, newLanguage);
                }
            }, UIAccess.current());
        }

        @RequiredUIAccess
        private void replacePattern(
            FileType type,
            @Nullable String oldPattern,
            @Nullable Language oldLanguage,
            FileNameMatcher matcher,
            @Nullable Language newLanguage
        ) {
            if (oldPattern != null) {
                FileNameMatcher oldMatcher = FileTypeManager.parseFromString(oldPattern);
                myEditedPatterns.removeAssociation(oldMatcher, type);
                if (oldLanguage != null) {
                    myEditedTemplateLanguages.removeAssociation(oldMatcher, oldLanguage);
                }
            }

            myEditedPatterns.addAssociation(matcher, type);
            if (newLanguage != null) {
                myEditedTemplateLanguages.addAssociation(matcher, newLanguage);
            }
            updatePatterns(matcher.getPresentableString());
        }

        private @Nullable FileType findExistingFileType(FileNameMatcher matcher) {
            FileType type = myEditedPatterns.findAssociatedFileType(matcher);
            if (type != null && type != UnknownFileType.INSTANCE) {
                return type;
            }

            FileType registeredType = FileTypeManager.getInstance().getFileTypeByExtension(matcher.getPresentableString());
            return registeredType != UnknownFileType.INSTANCE && registeredType.isReadOnly() ? registeredType : null;
        }

        private class AddFileTypeAction extends AddAction<FileType> {
            @RequiredUIAccess
            @Override
            protected void doAdd(AnActionEvent e) {
                //TODO: support adding binary file types...
                AbstractFileType type = new AbstractFileType(new SyntaxTable());
                showDialog(new CustomFileTypeDialogDescriptor(FileTypeLocalize.filetypeEditNewTitle(), type), () -> {
                    myEditedTypes.add(type);
                    updateFileTypes(type);
                });
            }
        }

        private class RemoveFileTypeAction extends RemoveAction<FileType> {
            @RequiredUIAccess
            @Override
            public void updateAtUI(AnActionEvent e) {
                super.updateAtUI(e);
                if (!canBeModified(myFileTypesBox.getValue())) {
                    e.getPresentation().setEnabled(false);
                }
            }

            @RequiredUIAccess
            @Override
            protected void doRemove(FileType type, AnActionEvent e) {
                FileType neighbour = getNeighbour(myFileTypes, type);
                myEditedTypes.remove(type);
                if (type instanceof UserFileType userFileType) {
                    myOriginalToEdited.remove(userFileType);
                }
                myEditedPatterns.removeAllAssociations(type);
                updateFileTypes(neighbour);
            }
        }

        private class EditFileTypeAction extends EditAction<FileType> {
            @RequiredUIAccess
            @Override
            public void updateAtUI(AnActionEvent e) {
                super.updateAtUI(e);
                if (!canBeModified(myFileTypesBox.getValue())) {
                    e.getPresentation().setEnabled(false);
                }
            }

            @RequiredUIAccess
            @Override
            protected void doEdit(FileType type, AnActionEvent e) {
                editFileType(type);
            }
        }

        private class AddPatternAction extends AddAction<String> {
            @RequiredUIAccess
            @Override
            protected void doAdd(AnActionEvent e) {
                editPattern(null);
            }
        }

        private class RemovePatternAction extends RemoveAction<String> {
            @RequiredUIAccess
            @Override
            protected void doRemove(String pattern, AnActionEvent e) {
                FileType type = myFileTypesBox.getValue();
                if (type != null) {
                    String neighbour = getNeighbour(myPatterns, pattern);
                    myEditedPatterns.removeAssociation(FileTypeManager.parseFromString(pattern), type);
                    updatePatterns(neighbour);
                }
            }
        }

        private class EditPatternAction extends EditAction<String> {
            @RequiredUIAccess
            @Override
            protected void doEdit(String pattern, AnActionEvent e) {
                editPattern(pattern);
            }
        }

        private class AddIgnoredPatternAction extends AddAction<String> {
            @RequiredUIAccess
            @Override
            protected void doAdd(AnActionEvent e) {
                InputBoxBuilder.text()
                    .title(FileTypeLocalize.filetypeIgnoredPatternTitle())
                    .text(FileTypeLocalize.filetypeIgnoredPatternPrompt())
                    .validator(pattern -> StringUtil.isEmptyOrSpaces(pattern) ? InputProblem.error(LocalizeValue.empty()) : null)
                    .showAsync(myIgnoredPatternsBox)
                    .whenCompleteAsync((pattern, error) -> {
                        if (error == null && !StringUtil.isEmptyOrSpaces(pattern) && !getIgnoredPatterns().contains(pattern.trim())) {
                            myIgnoredPatterns.add(pattern.trim());
                            myIgnoredPatternsBox.setValue(pattern.trim());
                        }
                    }, UIAccess.current());
            }
        }

        private class RemoveIgnoredPatternAction extends RemoveAction<String> {
            @RequiredUIAccess
            @Override
            protected void doRemove(String pattern, AnActionEvent e) {
                myIgnoredPatterns.remove(pattern);
            }
        }
    }

    private final FileTypeManagerImpl myManager;
    private @Nullable UI myUI;

    @Inject
    public FileTypeConfigurable(FileTypeManager fileTypeManager) {
        myManager = (FileTypeManagerImpl) fileTypeManager;
    }

    @Override
    public String getId() {
        return "preferences.fileType";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EDITOR_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return FileTypeLocalize.filetypeSettingsTitle();
    }

    private static boolean canBeModified(@Nullable FileType fileType) {
        return fileType instanceof AbstractFileType;
    }

    private static Collection<FileType> getModifiableFileTypes() {
        List<FileType> result = new ArrayList<>();
        for (FileType fileType : FileTypeManager.getInstance().getRegisteredFileTypes()) {
            if (!fileType.isReadOnly()) {
                result.add(fileType);
            }
        }
        return result;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        UI ui = new UI();
        myUI = ui;
        return ui.myRootLayout;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        UI ui = myUI;
        return ui != null && ui.isModified();
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui != null) {
            ui.apply();
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui != null) {
            ui.reset();
        }
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myUI = null;
    }
}
