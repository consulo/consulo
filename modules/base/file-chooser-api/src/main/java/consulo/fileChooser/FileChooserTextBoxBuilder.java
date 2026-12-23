/*
 * Copyright 2013-2020 consulo.io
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
package consulo.fileChooser;

import consulo.annotation.DeprecationInfo;
import consulo.component.ComponentManager;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.PseudoComponent;
import consulo.ui.TextBox;
import consulo.ui.TextBoxWithHistory;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.TextComponentAccessor;
import consulo.ui.ex.action.*;
import consulo.fileChooser.util.FileChooserUtil;
import consulo.ui.ex.localize.UILocalize;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Builder for {@link TextBox} with browse button. On click show file chooser dialog
 * <p>
 * If disposable is not set used {@link PlatformDataKeys#UI_DISPOSABLE)
 *
 * @author VISTALL
 * @since 2020-05-29
 */
public final class FileChooserTextBoxBuilder {
    private static AnAction STUB = new EmptyAction();

    private static class BrowseAction extends DumbAwareAction {
        private final Controller myController;

        public BrowseAction(Controller controller) {
            super(LocalizeValue.localizeTODO("Browse"), LocalizeValue.empty(), PlatformIconGroup.nodesFolderopened());
            myController = controller;
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            FileChooserDescriptor fileChooserDescriptor = (FileChooserDescriptor) myController.myFileChooserDescriptor.clone();
            fileChooserDescriptor.withTitle(myController.myDialogTitle);
            fileChooserDescriptor.withDescription(myController.myDialogDescription);

            String text = myController.myAccessor.getValue(myController.myTextBox);
            FileSystem chosenFileSystem = myController.myChosenFileSystem;
            Path toSelect = chosenFileSystem == null || chosenFileSystem == FileSystems.getDefault()
                ? FileChooserUtil.findExistingPathOrParent(text)
                : myController.getPathValue();

            FileChooserFactory.getInstance()
                .newBuilder(fileChooserDescriptor)
                .project(myController.myProject)
                .toSelect(toSelect)
                .showSingle()
                .whenComplete((path, error) -> {
                    if (error == null) {
                        // the machine of the path - a chooser of any machine may give a path of another one
                        myController.myChosenFileSystem = path.getFileSystem();
                        myController.myAccessor.setValue(myController.myTextBox, path.toString());
                        for (Consumer<Path> listener : myController.myPathListeners) {
                            listener.accept(path);
                        }
                    }
                });
        }
    }

    public static class Controller implements PseudoComponent {
        private final TextBox myTextBox;
        private final TextComponentAccessor<TextBox> myAccessor;
        private final @Nullable ComponentManager myProject;
        private final FileChooserDescriptor myFileChooserDescriptor;
        private final LocalizeValue myDialogTitle;
        private final LocalizeValue myDialogDescription;
        private @Nullable FileSystem myChosenFileSystem;
        private final List<Consumer<Path>> myPathListeners = new ArrayList<>();

        public Controller(FileChooserTextBoxBuilder builder) {
            myAccessor = builder.myTextBoxAccessor;
            myProject = builder.myProject;
            myFileChooserDescriptor = builder.myFileChooserDescriptor;
            myDialogTitle = builder.myDialogTitle;
            myDialogDescription = builder.myDialogDescription;

            List<String> history = builder.myHistory;
            myTextBox = history == null ? TextBox.create() : TextBoxWithHistory.create().setHistory(history);
            if (!builder.myDisableCompletion) {
                FileChooserFactory.getInstance().installFileCompletion(myTextBox, myFileChooserDescriptor, true, builder.myDisposable);
            }

            // replace stub by own action impl
            builder.myActions.replaceAll(action -> action == STUB ? new BrowseAction(this) : action);

            ActionGroup actionGroup = ActionGroup.newImmutableBuilder().addAll(builder.myActions).build();
            ActionToolbar toolbar =
                ActionToolbarFactory.getInstance().createActionToolbar("FileChooserTextBox", actionGroup, ActionToolbar.Style.INPLACE);

            toolbar.setTargetUIComponent(myTextBox);

            myTextBox.setSuffixComponent(toolbar.getUIComponent());
        }

        @RequiredUIAccess
        public void setValue(String text) {
            myAccessor.setValue(myTextBox, text);
        }

        @RequiredUIAccess
        public void setValue(String text, boolean fireListeners) {
            myAccessor.setValue(myTextBox, text, fireListeners);
        }

        @RequiredUIAccess
        public void setValue(VirtualFile value) {
            setValue(value.getPresentableUrl());
        }

        @RequiredUIAccess
        public String getValue() {
            return StringUtil.notNullize(myAccessor.getValue(myTextBox));
        }

        /**
         * The machine the text is a path of - null for the local one.
         */
        public void setFileSystem(@Nullable FileSystem fileSystem) {
            myChosenFileSystem = fileSystem;
        }

        /**
         * Called with every path chosen in the dialog - a path of any machine, when the descriptor allows it.
         */
        public void addPathChosenListener(Consumer<Path> listener) {
            myPathListeners.add(listener);
        }

        /**
         * The path of the text - on the machine of the path chosen last (the local one when nothing was chosen),
         * null when the text is not a path there.
         */
        @RequiredUIAccess
        public @Nullable Path getPathValue() {
            String text = getValue().trim();
            if (text.isEmpty()) {
                return null;
            }
            FileSystem fileSystem = myChosenFileSystem != null ? myChosenFileSystem : FileSystems.getDefault();
            try {
                return fileSystem.getPath(text);
            }
            catch (InvalidPathException e) {
                return null;
            }
        }

        @RequiredUIAccess
        @Override
        public TextBox getComponent() {
            return myTextBox;
        }
    }

    public static FileChooserTextBoxBuilder create(@Nullable ComponentManager project) {
        return new FileChooserTextBoxBuilder(project);
    }

    private final @Nullable ComponentManager myProject;

    private LocalizeValue myDialogTitle = UILocalize.fileChooserDefaultTitle();

    private LocalizeValue myDialogDescription = LocalizeValue.empty();

    private FileChooserDescriptor myFileChooserDescriptor = new FileChooserDescriptor(true, false, false, false, false, false);

    private TextComponentAccessor<TextBox> myTextBoxAccessor = TextComponentAccessor.TEXT_BOX_WHOLE_TEXT;

    private List<AnAction> myActions = new ArrayList<>(1);

    private boolean myDisableCompletion;

    private @Nullable List<String> myHistory;

    private @Nullable Disposable myDisposable = null;

    private FileChooserTextBoxBuilder(@Nullable ComponentManager project) {
        myProject = project;
        myActions.add(STUB);
    }

    public FileChooserTextBoxBuilder dialogTitle(LocalizeValue dialogTitle) {
        myDialogTitle = dialogTitle;
        return this;
    }

    @Deprecated
    @DeprecationInfo("Use #dialogTitle(LocalizeValue)")
    public FileChooserTextBoxBuilder dialogTitle(String dialogTitle) {
        return dialogTitle(LocalizeValue.of(dialogTitle));
    }

    public FileChooserTextBoxBuilder dialogDescription(LocalizeValue dialogDescription) {
        myDialogDescription = dialogDescription;
        return this;
    }

    @Deprecated
    @DeprecationInfo("Use #dialogDescription(LocalizeValue)")
    public FileChooserTextBoxBuilder dialogDescription(String dialogDescription) {
        return dialogTitle(LocalizeValue.of(dialogDescription));
    }

    public FileChooserTextBoxBuilder fileChooserDescriptor(FileChooserDescriptor chooserDescriptor) {
        myFileChooserDescriptor = chooserDescriptor;
        return this;
    }

    public FileChooserTextBoxBuilder textBoxAccessor(TextComponentAccessor<TextBox> componentAccessor) {
        myTextBoxAccessor = componentAccessor;
        return this;
    }

    public FileChooserTextBoxBuilder firstActions(AnAction... actions) {
        for (AnAction action : actions) {
            myActions.addFirst(action);
        }
        return this;
    }

    public FileChooserTextBoxBuilder lastActions(AnAction... actions) {
        for (AnAction action : actions) {
            myActions.addLast(action);
        }
        return this;
    }

    /**
     * Offers these earlier entered paths in a drop-down of the text box.
     */
    public FileChooserTextBoxBuilder history(List<String> history) {
        myHistory = List.copyOf(history);
        return this;
    }

    public FileChooserTextBoxBuilder disableCompletion() {
        myDisableCompletion = true;
        return this;
    }

    public FileChooserTextBoxBuilder uiDisposable(Disposable disposable) {
        myDisposable = disposable;
        return this;
    }

    @RequiredUIAccess
    public Controller build() {
        return new Controller(this);
    }
}
