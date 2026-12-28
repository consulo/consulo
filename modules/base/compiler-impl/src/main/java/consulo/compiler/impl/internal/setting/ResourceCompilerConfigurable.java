/*
 * Copyright 2013-2016 consulo.io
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
package consulo.compiler.impl.internal.setting;

import consulo.annotation.component.ExtensionImpl;
import consulo.compiler.localize.CompilerLocalize;
import consulo.compiler.resourceCompiler.ResourceCompilerConfiguration;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurationException;
import consulo.configurable.ProjectConfigurable;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.InputBoxBuilder;
import consulo.ui.InputProblem;
import consulo.ui.InputValidator;
import consulo.ui.InputValidators;
import consulo.ui.ListBox;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.localize.UILocalize;
import consulo.ui.ex.toolbar.AddAction;
import consulo.ui.ex.toolbar.DownMoveAction;
import consulo.ui.ex.toolbar.EditAction;
import consulo.ui.ex.toolbar.ToolbarDecoratorBuilderFactory;
import consulo.ui.ex.toolbar.UpMoveAction;
import consulo.ui.layout.DockLayout;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.Comparing;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.PatternSyntaxException;

/**
 * @author VISTALL
 * @since 2013-06-12
 */
@ExtensionImpl
public class ResourceCompilerConfigurable implements ProjectConfigurable, Configurable.NoScroll {
    private static class PatternList {
        private final MutableFlatDataModel<String> myPatterns = FlatDataModel.of(List.of());
        private final ListBox<String> myListBox = ListBox.create(myPatterns);
        private final Component myComponent;

        @RequiredUIAccess
        private PatternList(ToolbarDecoratorBuilderFactory toolbarFactory) {
            myListBox.setPlaceholder(UILocalize.messageNothingtoshow());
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
                        add();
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

            DockLayout layout = DockLayout.create();
            layout.center(decorated);
            layout.bottom(HtmlLabel.create(CompilerLocalize.resourceCompilerPatternsHint()));
            myComponent = layout;
        }

        @RequiredUIAccess
        private void add() {
            askPattern("", pattern -> {
                myPatterns.add(pattern);
                myListBox.setValue(pattern);
            });
        }

        @RequiredUIAccess
        private void edit(String oldPattern) {
            askPattern(oldPattern, newPattern -> {
                List<String> patterns = getPatterns();
                patterns.replaceAll(pattern -> pattern.equals(oldPattern) ? newPattern : pattern);
                myPatterns.replaceAll(patterns);
                myListBox.setValue(newPattern);
            });
        }

        @RequiredUIAccess
        private void askPattern(String initialValue, @RequiredUIAccess Consumer<String> consumer) {
            InputValidator<String> validator = InputValidators.nonEmpty(CompilerLocalize.resourceCompilerPatternErrorEmpty())
                .and(InputValidators.uniqueExcept(this::getPatterns, initialValue, CompilerLocalize.resourceCompilerPatternErrorExists()))
                .and(ResourceCompilerConfigurable::checkSyntax);

            InputBoxBuilder.text()
                .title(CompilerLocalize.resourceCompilerPatternTitle())
                .text(CompilerLocalize.resourceCompilerPatternPrompt())
                .value(initialValue)
                .validator(validator)
                .showAsync(myListBox)
                .whenCompleteAsync((pattern, error) -> {
                    if (error == null && pattern != null) {
                        consumer.accept(pattern);
                    }
                }, UIAccess.current());
        }

        private List<String> getPatterns() {
            List<String> patterns = new ArrayList<>();
            myPatterns.forEach(patterns::add);
            return patterns;
        }
    }

    private static final Logger LOG = Logger.getInstance(ResourceCompilerConfigurable.class);

    private final ResourceCompilerConfiguration myConfiguration;
    private final ToolbarDecoratorBuilderFactory myToolbarDecoratorBuilderFactory;

    private @Nullable PatternList myList;

    @Inject
    public ResourceCompilerConfigurable(
        ResourceCompilerConfiguration configuration,
        ToolbarDecoratorBuilderFactory toolbarDecoratorBuilderFactory
    ) {
        myConfiguration = configuration;
        myToolbarDecoratorBuilderFactory = toolbarDecoratorBuilderFactory;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return CompilerLocalize.resourceCompilerDescription();
    }

    @Override
    public String getId() {
        return "project.propCompiler.resourceCompiler";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.COMPILER_GROUP;
    }

    private static @Nullable InputProblem checkSyntax(String pattern) {
        try {
            ResourceCompilerConfiguration.convertToRegexp(pattern.trim());
            return null;
        }
        catch (PatternSyntaxException e) {
            return InputProblem.error(LocalizeValue.ofNullable(e.getMessage()));
        }
    }

    @RequiredUIAccess
    @Override
    public Component createUIComponent(Disposable parentDisposable) {
        PatternList list = new PatternList(myToolbarDecoratorBuilderFactory);
        myList = list;
        return list.myComponent;
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        PatternList list = myList;
        return list != null
            && !Comparing.haveEqualElements(list.getPatterns(), new LinkedHashSet<>(myConfiguration.getResourceFilePatterns()));
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        PatternList list = myList;
        if (list == null) {
            return;
        }

        myConfiguration.removeResourceFilePatterns();

        for (String pattern : list.getPatterns()) {
            try {
                myConfiguration.addResourceFilePattern(pattern);
            }
            catch (PatternSyntaxException e) {
                LOG.warn("Wrong resource pattern: " + pattern, e);
            }
        }
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        PatternList list = myList;
        if (list == null) {
            return;
        }

        myConfiguration.convertPatterns();

        // a list box tells its rows apart by their value
        list.myPatterns.replaceAll(new LinkedHashSet<>(myConfiguration.getResourceFilePatterns()));
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myList = null;
    }
}
