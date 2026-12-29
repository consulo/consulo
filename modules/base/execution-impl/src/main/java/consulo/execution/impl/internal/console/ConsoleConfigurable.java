package consulo.execution.impl.internal.console;

import consulo.annotation.component.ExtensionImpl;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.SearchableConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.execution.localize.ExecutionLocalize;
import consulo.localize.LocalizeManager;
import consulo.localize.LocalizeValue;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputValidators;
import consulo.ui.ListBox;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.SplitLayoutPosition;
import consulo.ui.layout.TwoComponentSplitLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.ui.util.LabeledBuilder;
import consulo.util.io.CharsetToolkit;
import consulo.virtualFileSystem.encoding.ApplicationEncodingManager;
import consulo.virtualFileSystem.encoding.EncodingReference;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * @author peter
 */
@ExtensionImpl
public class ConsoleConfigurable implements SearchableConfigurable, Configurable.NoScroll, ApplicationConfigurable {
    private static class UI {
        private final MutableFlatDataModel<EncodingReference> myEncodings = FlatDataModel.of(List.of());
        private final ComboBox<EncodingReference> myEncodingBox = ComboBox.create(myEncodings);
        private final PatternList myPositiveList;
        private final PatternList myNegativeList;
        private final DockLayout myLayout;

        @RequiredUIAccess
        private UI(ToolbarDecoratorBuilderFactory toolbarFactory) {
            myEncodingBox.setTextRenderer(UI::getEncodingName);

            myPositiveList = new PatternList(
                toolbarFactory,
                ExecutionLocalize.consoleFoldingPositiveTitle(),
                ExecutionLocalize.consoleFoldingPositiveEmpty(),
                ExecutionLocalize.consoleFoldingPositivePrompt()
            );
            myNegativeList = new PatternList(
                toolbarFactory,
                ExecutionLocalize.consoleFoldingNegativeTitle(),
                ExecutionLocalize.consoleFoldingNegativeEmpty(),
                ExecutionLocalize.consoleFoldingNegativePrompt()
            );

            TwoComponentSplitLayout lists = TwoComponentSplitLayout.create(SplitLayoutPosition.VERTICAL);
            lists.setFirstComponent(myPositiveList.myComponent);
            lists.setSecondComponent(myNegativeList.myComponent);
            lists.setProportion(50);

            myLayout = DockLayout.create();
            myLayout.top(LabeledBuilder.sided(ExecutionLocalize.comboboxConsoleDefaultEncodingLabel(), myEncodingBox));
            myLayout.center(lists);
        }

        private static LocalizeValue getEncodingName(@Nullable EncodingReference reference) {
            if (reference == null) {
                return LocalizeValue.empty();
            }

            Locale locale = LocalizeManager.get().getLocale();
            Charset charset = reference.getCharset();
            if (charset == null) {
                return ExecutionLocalize.encodingNameSystemDefault(CharsetToolkit.getDefaultSystemCharset().displayName(locale));
            }
            return LocalizeValue.of(charset.displayName(locale));
        }

        /**
         * The system encoding, the favorite ones, then all others.
         */
        @RequiredUIAccess
        private void resetEncodings(Collection<Charset> favorites, EncodingReference selected) {
            Set<EncodingReference> references = new LinkedHashSet<>();
            references.add(EncodingReference.DEFAULT);
            favorites.forEach(charset -> references.add(new EncodingReference(charset)));
            Charset.availableCharsets().values().forEach(charset -> references.add(new EncodingReference(charset)));
            references.add(selected);

            myEncodings.replaceAll(references);
            myEncodingBox.setValue(selected);
        }

        @RequiredUIAccess
        private EncodingReference getEncoding() {
            return Objects.requireNonNullElse(myEncodingBox.getValue(), EncodingReference.DEFAULT);
        }
    }

    private static class PatternList {
        private final LocalizeValue myPrompt;
        private final MutableFlatDataModel<String> myPatterns = FlatDataModel.of(List.of());
        private final ListBox<String> myListBox = ListBox.create(myPatterns);
        private final Component myComponent;

        @RequiredUIAccess
        private PatternList(
            ToolbarDecoratorBuilderFactory toolbarFactory,
            LocalizeValue title,
            LocalizeValue emptyText,
            LocalizeValue prompt
        ) {
            myPrompt = prompt;
            myListBox.setPlaceholder(emptyText);
            myListBox.addDoubleClickListener(event -> {
                String pattern = event.getValue();
                if (pattern != null) {
                    edit(pattern);
                }
            });

            Component decorated = toolbarFactory
                .create(myListBox)
                .addOrReplaceAction(new AddAction<String>() {
                    @Override
                    @RequiredUIAccess
                    protected void doAdd(AnActionEvent e) {
                        askPattern("", pattern -> add(pattern));
                    }
                })
                .addOrReplaceAction(new EditAction<String>() {
                    @Override
                    @RequiredUIAccess
                    protected void doEdit(String pattern, AnActionEvent e) {
                        edit(pattern);
                    }
                })
                .disableAction(UpMoveAction.class)
                .disableAction(DownMoveAction.class)
                .build();
            myComponent = LabeledLayout.create(title, decorated, LabeledLayoutStyle.NO_INDENT);
        }

        @RequiredUIAccess
        private void edit(String oldPattern) {
            askPattern(oldPattern, pattern -> replace(oldPattern, pattern));
        }

        @RequiredUIAccess
        private void askPattern(String initialValue, @RequiredUIAccess Consumer<String> consumer) {
            InputBoxBuilder.text()
                .title(ExecutionLocalize.consoleFoldingPatternTitle())
                .text(myPrompt)
                .asQuestion()
                .value(initialValue)
                .validator(InputValidators.nonEmpty(ExecutionLocalize.consoleFoldingPatternErrorEmpty()))
                .showAsync(myListBox)
                .whenCompleteAsync((pattern, error) -> {
                    if (error == null && pattern != null) {
                        consumer.accept(pattern);
                    }
                }, UIAccess.current());
        }

        @RequiredUIAccess
        private void add(String pattern) {
            if (myPatterns.indexOf(pattern) < 0) {
                myPatterns.add(pattern);
            }
            myListBox.setValue(pattern);
        }

        @RequiredUIAccess
        private void replace(String oldPattern, String newPattern) {
            List<String> patterns = getPatterns();
            patterns.replaceAll(pattern -> pattern.equals(oldPattern) ? newPattern : pattern);
            setPatterns(patterns);
            myListBox.setValue(newPattern);
        }

        /**
         * A pattern which is there twice is shown once, it changes nothing.
         */
        @RequiredUIAccess
        private void setPatterns(List<String> patterns) {
            myPatterns.replaceAll(new LinkedHashSet<>(patterns));
        }

        private List<String> getPatterns() {
            List<String> patterns = new ArrayList<>();
            myPatterns.forEach(patterns::add);
            return patterns;
        }

        private boolean isModified(List<String> patterns) {
            return !getPatterns().equals(new ArrayList<>(new LinkedHashSet<>(patterns)));
        }

        private void applyTo(List<String> patterns) {
            patterns.clear();
            patterns.addAll(getPatterns());
        }
    }

    private final Provider<ConsoleFoldingSettings> mySettings;
    private final ApplicationEncodingManager myApplicationEncodingManager;
    private final ToolbarDecoratorBuilderFactory myToolbarDecoratorBuilderFactory;

    private @Nullable UI myUI;

    @Inject
    public ConsoleConfigurable(
        Provider<ConsoleFoldingSettings> settings,
        ApplicationEncodingManager applicationEncodingManager,
        ToolbarDecoratorBuilderFactory toolbarDecoratorBuilderFactory
    ) {
        mySettings = settings;
        myApplicationEncodingManager = applicationEncodingManager;
        myToolbarDecoratorBuilderFactory = toolbarDecoratorBuilderFactory;
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable disposable) {
        UI ui = myUI;
        if (ui == null) {
            ui = new UI(myToolbarDecoratorBuilderFactory);
            myUI = ui;
        }
        return ui.myLayout;
    }

    @RequiredUIAccess
    public void addRule(String rule) {
        UI ui = myUI;
        if (ui != null) {
            ui.myPositiveList.add(rule);
        }
    }

    @Override
    @RequiredUIAccess
    public boolean isModified() {
        UI ui = myUI;
        if (ui == null) {
            return false;
        }

        ConsoleFoldingSettings settings = mySettings.get();
        return ui.myPositiveList.isModified(settings.getPositivePatterns())
            || ui.myNegativeList.isModified(settings.getNegativePatterns())
            || !ui.getEncoding().equals(myApplicationEncodingManager.getDefaultConsoleEncodingReference());
    }

    @Override
    @RequiredUIAccess
    public void apply() throws ConfigurationException {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        ConsoleFoldingSettings settings = mySettings.get();
        ui.myPositiveList.applyTo(settings.getPositivePatterns());
        ui.myNegativeList.applyTo(settings.getNegativePatterns());

        myApplicationEncodingManager.setDefaultConsoleEncodingReference(ui.getEncoding());
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        UI ui = myUI;
        if (ui == null) {
            return;
        }

        ConsoleFoldingSettings settings = mySettings.get();
        ui.myPositiveList.setPatterns(settings.getPositivePatterns());
        ui.myNegativeList.setPatterns(settings.getNegativePatterns());

        ui.resetEncodings(
            myApplicationEncodingManager.getFavorites(),
            myApplicationEncodingManager.getDefaultConsoleEncodingReference()
        );
    }

    @Override
    @RequiredUIAccess
    public void disposeUIResources() {
        myUI = null;
    }

    @Override
    public String getId() {
        return "execution.console.folding";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.EXECUTION_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return ExecutionLocalize.consoleConfigurableName();
    }
}
