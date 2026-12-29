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
package consulo.ide.impl.idea.unscramble;

import consulo.configurable.ConfigurationException;
import consulo.configurable.UnnamedConfigurable;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.execution.unscramble.AnalyzeStacktraceUtil;
import consulo.execution.unscramble.StacktraceAnalyzer;
import consulo.execution.unscramble.UnscrambleDialogOptionProvider;
import consulo.execution.unscramble.UnscrambleSupport;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.fileChooser.FileChooserTextBoxBuilder;
import consulo.ide.localize.IdeLocalize;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.plain.PlainTextFileType;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.Window;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.dialog.DialogDescriptor;
import consulo.ui.ex.dialog.DialogValue;
import consulo.ui.ex.dialog.action.DialogCancelAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.StringUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Asks for a stack trace, the one in the clipboard at first, and how to read it.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class UnscrambleDialogDescriptor extends DialogDescriptor {
    private final class NormalizeAction extends DumbAwareAction {
        private NormalizeAction() {
            super(IdeLocalize.unscrambleNormalizeButton(), LocalizeValue.empty(), null);
        }

        @RequiredUIAccess
        @Override
        public void actionPerformed(AnActionEvent e) {
            setStacktrace(getAnalyzer().normalizeStacktrace(getStacktrace()));
        }
    }

    private final Project myProject;
    private final UnscrambleManager myUnscrambleManager;

    private final ComboBox<StacktraceAnalyzer> myAnalyzerBox;
    private final CheckBox myUseUnscramblerBox = CheckBox.create(IdeLocalize.unscrambleUseUnscramblerCheckbox());
    private final Label myUnscramblerLabel = Label.create(IdeLocalize.unscrambleUnscramblerCombobox());
    private final MutableFlatDataModel<UnscrambleSupport> myUnscramblers = FlatDataModel.of(List.of());
    private final ComboBox<UnscrambleSupport> myUnscramblerBox = ComboBox.create(myUnscramblers);
    private final Label myLogFileLabel = Label.create(IdeLocalize.unscrambleLogPathLabel());
    private final EditorBox myStacktraceBox;
    private final boolean myPasteFromClipboard;
    private final List<UnnamedConfigurable> myOptions = new ArrayList<>();

    private FileChooserTextBoxBuilder.@Nullable Controller myLogFileBox;

    /**
     * @param stacktrace null to take the text of the clipboard
     * @param analyzer   null for the one the project prefers
     */
    @RequiredUIAccess
    UnscrambleDialogDescriptor(
        Project project,
        UnscrambleManager unscrambleManager,
        EditorBoxBuilderFactory editorBoxBuilderFactory,
        @Nullable String stacktrace,
        @Nullable StacktraceAnalyzer analyzer
    ) {
        super(IdeLocalize.unscrambleDialogTitle());
        myProject = project;
        myUnscrambleManager = unscrambleManager;
        myPasteFromClipboard = stacktrace == null;

        List<StacktraceAnalyzer> analyzers = project.getApplication().getExtensionList(StacktraceAnalyzer.class);
        StacktraceAnalyzer preferred = analyzer == null
            ? ContainerUtil.find(analyzers, candidate -> candidate.isPreferredForProject(project))
            : analyzer;
        myAnalyzerBox = ComboBox.create(analyzers);
        myAnalyzerBox.setTextRenderer(item -> item == null ? LocalizeValue.empty() : item.getName());
        myAnalyzerBox.setValue(preferred == null ? analyzers.getFirst() : preferred, false);

        myUnscramblerBox.setTextRenderer(item -> item == null ? LocalizeValue.empty() : item.getName());

        myStacktraceBox = editorBoxBuilderFactory.create(project)
            .fileType(PlainTextFileType.INSTANCE)
            .multiline()
            .editorFont()
            .build();
        if (stacktrace != null) {
            setStacktrace(stacktrace);
        }
    }

    @Override
    public String getHelpId() {
        return "find.analyzeStackTrace";
    }

    @Override
    public WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofFont(70, 48);
    }

    @Override
    public String getDimensionServiceKey() {
        return UnscrambleDialogDescriptor.class.getName();
    }

    @Override
    public AnAction[] createActions(boolean inverseOrder) {
        return inverseOrder
            ? new AnAction[]{new NormalizeAction(), new DialogCancelAction(), createOkAction()}
            : new AnAction[]{createOkAction(), new DialogCancelAction(), new NormalizeAction()};
    }

    @RequiredUIAccess
    @Override
    public Component createCenterComponent(Disposable uiDisposable) {
        FileChooserTextBoxBuilder.Controller logFileBox = FileChooserTextBoxBuilder.create(myProject)
            .fileChooserDescriptor(FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor())
            .history(myUnscrambleManager.getLogFiles())
            .uiDisposable(uiDisposable)
            .build();
        logFileBox.setValue(myUnscrambleManager.getLastLogFile());
        myLogFileBox = logFileBox;

        resetUnscramblers();
        myAnalyzerBox.addValueListener(event -> resetUnscramblers());
        myUseUnscramblerBox.addValueListener(event -> updateUnscramblerEnabled());
        myStacktraceBox.addValueListener(event -> updateOkButtonState());
        if (myPasteFromClipboard) {
            pasteFromClipboard();
        }

        DockLayout stacktracePanel = DockLayout.create(Space.SMALL);
        stacktracePanel.top(Label.create(IdeLocalize.unscrambleStacktraceCaption()));
        stacktracePanel.center(myStacktraceBox);

        DockLayout layout = DockLayout.create(Space.MEDIUM);
        layout.top(
            FormBuilder.create()
                .addLabeled(IdeLocalize.unscrambleAnalyzerCombobox(), myAnalyzerBox)
                .addLabeled(LocalizeValue.empty(), myUseUnscramblerBox)
                .addLabeled(myUnscramblerLabel, myUnscramblerBox)
                .addLabeled(myLogFileLabel, logFileBox.getComponent())
                .build()
        );
        layout.center(stacktracePanel);
        layout.bottom(createOptions(uiDisposable));
        return layout;
    }

    @RequiredUIAccess
    private Component createOptions(Disposable uiDisposable) {
        CheckBox onTheFlyBox = CheckBox.create(IdeLocalize.unscrambleOnTheFlyCheckbox(), myUnscrambleManager.isEnabled());
        // at once: it is about the stack traces to come, there does not have to be one to analyze now
        onTheFlyBox.addValueListener(event -> myUnscrambleManager.setEnabled(onTheFlyBox.getValueOrError()));

        VerticalLayout layout = VerticalLayout.create();
        layout.add(onTheFlyBox);
        myProject.getExtensionPoint(UnscrambleDialogOptionProvider.class).forEach(provider -> {
            UnnamedConfigurable option = provider.createConfigurable();
            if (option == null) {
                return;
            }
            Component component = option.createUIComponent(uiDisposable);
            if (component != null) {
                layout.add(component);
            }
            option.reset();
            myOptions.add(option);
            Disposer.register(uiDisposable, option::disposeUIResources);
        });
        return layout;
    }

    @RequiredUIAccess
    @Override
    public Component getPreferredFocusedComponent() {
        return myStacktraceBox;
    }

    /**
     * Offers the unscramblers which know the stack traces of the chosen analyzer.
     */
    @RequiredUIAccess
    private void resetUnscramblers() {
        StacktraceAnalyzer analyzer = getAnalyzer();
        List<UnscrambleSupport> unscramblers = myUnscrambleManager.getUnscramblers(analyzer);
        UnscrambleSupport last = myUnscrambleManager.getLastUnscrambler(analyzer);

        myUnscramblers.replaceAll(unscramblers);
        myUnscramblerBox.setValue(last == null ? ContainerUtil.getFirstItem(unscramblers) : last, false);
        myUseUnscramblerBox.setValue(last != null, false);
        myUseUnscramblerBox.setEnabled(!unscramblers.isEmpty());
        updateUnscramblerEnabled();
    }

    @RequiredUIAccess
    private void updateUnscramblerEnabled() {
        boolean enabled = myUseUnscramblerBox.getValueOrError();
        myUnscramblerLabel.setEnabled(enabled);
        myUnscramblerBox.setEnabled(enabled);
        myLogFileLabel.setEnabled(enabled);
        if (myLogFileBox != null) {
            myLogFileBox.getComponent().setEnabled(enabled);
        }
    }

    @RequiredUIAccess
    private void pasteFromClipboard() {
        UIAccess uiAccess = UIAccess.current();
        AnalyzeStacktraceUtil.getTextInClipboard().whenCompleteAsync((text, error) -> {
            // the clipboard can answer after the user began to type
            if (error == null && text != null && getStacktrace().isEmpty()) {
                setStacktrace(text);
            }
        }, uiAccess);
    }

    private StacktraceAnalyzer getAnalyzer() {
        return myAnalyzerBox.getValueOrError();
    }

    private @Nullable UnscrambleSupport getUnscrambler() {
        return myUseUnscramblerBox.getValueOrError() ? myUnscramblerBox.getValue() : null;
    }

    private String getStacktrace() {
        return StringUtil.notNullize(myStacktraceBox.getValue());
    }

    @RequiredUIAccess
    private void setStacktrace(String stacktrace) {
        myStacktraceBox.setValue(StringUtil.convertLineSeparators(stacktrace));
    }

    @Override
    public boolean doUpdateOkButtonState() {
        return !getStacktrace().isBlank();
    }

    @RequiredUIAccess
    @Override
    public boolean canHandle(AnAction action, @Nullable DialogValue value, Window window) {
        if (value != getOkValue()) {
            return true;
        }

        try {
            for (UnnamedConfigurable option : myOptions) {
                if (option.isModified()) {
                    option.apply();
                }
            }
        }
        catch (ConfigurationException e) {
            MessageBoxes.okError(LocalizeValue.ofNullable(e.getMessage())).title(getTitle()).showAsync(window);
            return false;
        }

        myUnscrambleManager.setLastUnscrambler(getUnscrambler());
        myUnscrambleManager.setLastLogFile(getLogFile());
        return true;
    }

    private String getLogFile() {
        return myLogFileBox == null ? "" : myLogFileBox.getValue().trim();
    }

    /**
     * What was asked for, once the dialog is closed with OK.
     */
    StacktraceAnalysis createAnalysis() {
        return new StacktraceAnalysis(getAnalyzer(), getUnscrambler(), getLogFile(), getStacktrace());
    }
}
