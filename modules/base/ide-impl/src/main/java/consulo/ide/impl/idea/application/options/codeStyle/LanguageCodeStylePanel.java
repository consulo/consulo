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
package consulo.ide.impl.idea.application.options.codeStyle;

import consulo.application.Application;
import consulo.application.localize.ApplicationLocalize;
import consulo.configurable.ConfigurationException;
import consulo.dataContext.DataManager;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.language.Language;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.arrangement.Rearranger;
import consulo.language.codeStyle.arrangement.std.ArrangementStandardSettingsAware;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.impl.internal.ui.CodeStylePagesPanel;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStylePage;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.codeStyle.ui.setting.arrangement.ArrangementSettingsPanel;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.HyperlinkEvent;
import consulo.ui.ex.action.ActionGroup;
import consulo.ui.ex.action.DumbAwareAction;
import consulo.ui.ex.awtUnsafe.TargetAWT;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.HorizontalLayout;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The code style of a described language.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public class LanguageCodeStylePanel extends SchemeCodeStylePanel {
    private final CodeStyleDescription myDescription;
    private final CodeStylePagesPanel myPagesPanel;
    // the panel edits the settings of one scheme at a time
    private final @Nullable ArrangementSettingsPanel myArrangementPanel;

    @RequiredUIAccess
    public LanguageCodeStylePanel(CodeStyleSchemesModelImpl model, CodeStyleDescription description, Disposable uiDisposable) {
        super(model);
        myDescription = description;
        myPagesPanel = new CodeStylePagesPanel(model.getProject(), description, uiDisposable);
        myArrangementPanel = createArrangementPanel(model, description);
        if (myArrangementPanel != null) {
            Disposer.register(uiDisposable, myArrangementPanel);
            myPagesPanel.addTab(
                ApplicationLocalize.arrangementTitleSettingsTab(),
                TargetAWT.wrap(Objects.requireNonNull(myArrangementPanel.getPanel()))
            );
        }
        init(myPagesPanel.getComponent());
    }

    private CodeStyleValues getValues(CodeStyleSettings settings) {
        return settings.getValues(myDescription.getLanguage());
    }

    @Override
    @RequiredUIAccess
    protected void show(EditedScheme scheme) {
        myPagesPanel.show(getValues(scheme.edited()));
        if (myArrangementPanel != null) {
            myArrangementPanel.reset(scheme.edited());
        }
    }

    @Override
    @RequiredUIAccess
    protected void saveShown(EditedScheme scheme) {
        // the rules which are there by default are not written
        if (myArrangementPanel != null && myArrangementPanel.isModified(scheme.edited())) {
            myArrangementPanel.apply(scheme.edited());
        }
    }

    @Override
    @RequiredUIAccess
    protected boolean isModified(EditedScheme scheme) {
        return isShown(scheme) && myPagesPanel.findProblem() != null
            || !getValues(scheme.edited()).isSame(getValues(scheme.target()));
    }

    @Override
    @RequiredUIAccess
    protected void check(EditedScheme scheme) throws ConfigurationException {
        LocalizeValue problem = isShown(scheme) ? myPagesPanel.findProblem() : null;
        if (problem != null) {
            throw new ConfigurationException(problem);
        }
    }

    /**
     * Some values are inherited from the general ones.
     */
    @Override
    @RequiredUIAccess
    protected void onSettingsChanged() {
        updateFields();
    }

    /**
     * Shows the values again, after they were changed in another way than with the fields. The arrangement has no values.
     */
    @RequiredUIAccess
    private void updateFields() {
        EditedScheme scheme = getShownScheme();
        if (scheme != null) {
            myPagesPanel.show(getValues(scheme.edited()));
        }
    }

    @Override
    @RequiredUIAccess
    protected Component createTop(Component schemes) {
        Hyperlink link = Hyperlink.create(CodeStyleLocalize.actionSetFrom(), this::showSetFromPopup);
        DockLayout top = DockLayout.create();
        top.left(schemes);
        HorizontalLayout right = HorizontalLayout.create();
        right.add(link);
        right.paddingBuilder().rightSet(Space.LARGE).apply();
        top.right(right);
        return top;
    }

    /**
     * Offers the languages whose options can be taken over.
     */
    @RequiredUIAccess
    private void showSetFromPopup(HyperlinkEvent event) {
        ActionGroup.Builder group = ActionGroup.newImmutableBuilder();
        CodeStyleDescription.getAll().stream()
            .filter(description -> description != myDescription && !description.getPages().isEmpty())
            .sorted(Comparator.comparing(description -> description.getLanguage().getDisplayName().get(), String.CASE_INSENSITIVE_ORDER))
            .forEach(description -> group.add(DumbAwareAction.create(
                description.getLanguage().getDisplayName(),
                e -> setFrom(description)
            )));

        JBPopupFactory.getInstance()
            .createActionGroupPopup(
                null,
                group.build(),
                DataManager.getInstance().getDataContext(event.getComponent()),
                JBPopupFactory.ActionSelectionAid.SPEEDSEARCH,
                false
            )
            .showBy(event.getComponent(), null);
    }

    /**
     * Takes over the options which both languages have on their pages.
     */
    @RequiredUIAccess
    private void setFrom(CodeStyleDescription other) {
        EditedScheme scheme = getShownScheme();
        if (scheme == null) {
            return;
        }

        CodeStyleValues values = getValues(scheme.edited());
        CodeStyleValues otherValues = scheme.edited().getValues(other.getLanguage());
        Set<CodeStyleProperty<?>> otherProperties = getStandardProperties(other);
        for (CodeStyleProperty<?> property : getStandardProperties(myDescription)) {
            if (otherProperties.contains(property)) {
                copy(property, otherValues, values);
            }
        }
        updateFields();
    }

    private static <T> void copy(CodeStyleProperty<T> property, CodeStyleValues from, CodeStyleValues to) {
        T value = from.getEnabled(property);
        // an inherited value stays inherited
        if (!value.equals(to.getEnabled(property))) {
            to.set(property, value);
        }
    }

    private static Set<CodeStyleProperty<?>> getStandardProperties(CodeStyleDescription description) {
        Set<CodeStyleProperty<?>> properties = new LinkedHashSet<>();
        for (CodeStylePage page : description.getPages()) {
            for (CodeStylePage.Section section : page.getSections()) {
                for (CodeStylePage.Row<?> row : section.getRows()) {
                    if (row.property().getGroup() == StandardCodeStyle.GROUP) {
                        properties.add(row.property());
                    }
                }
            }
        }
        return properties;
    }

    @Override
    @RequiredUIAccess
    protected void apply(EditedScheme scheme) {
        getValues(scheme.target()).copyFrom(getValues(scheme.edited()));
    }

    @Override
    @RequiredUIAccess
    public void selectTab(LocalizeValue title) {
        myPagesPanel.selectTab(title);
    }

    /**
     * The rules of the arrangement can only be edited on Swing yet.
     */
    @RequiredUIAccess
    private static @Nullable ArrangementSettingsPanel createArrangementPanel(CodeStyleSchemesModelImpl model, CodeStyleDescription description) {
        Language language = description.getLanguage();
        FileType fileType = language.getAssociatedFileType();
        if (fileType == null
            || !Application.get().isSwingApplication()
            || !(Rearranger.forLanguage(language) instanceof ArrangementStandardSettingsAware)) {
            return null;
        }

        return new ArrangementSettingsPanel(model.getSelectedScheme().getCodeStyleSettings(), language) {
            @Override
            protected int getRightMargin() {
                return 80;
            }

            @Override
            protected FileType getFileType() {
                return fileType;
            }

            @Override
            protected @Nullable String getPreviewText() {
                return null;
            }
        };
    }
}
