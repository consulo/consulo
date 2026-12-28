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
package consulo.ide.impl.eap;

import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.application.eap.EarlyAccessProgramDescriptor;
import consulo.application.eap.EarlyAccessProgramManager;
import consulo.configurable.ApplicationConfigurable;
import consulo.configurable.Configurable;
import consulo.configurable.ConfigurableSession;
import consulo.configurable.ConfigurationException;
import consulo.configurable.StandardConfigurableIds;
import consulo.disposer.Disposable;
import consulo.ide.localize.IdeLocalize;
import consulo.localize.LocalizeValue;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Card;
import consulo.ui.CardStyle;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.HtmlLabel;
import consulo.ui.Label;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.ScrollableLayout;
import consulo.ui.layout.ScrollableLayoutOptions;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.style.ComponentColors;
import consulo.ui.util.Indenter;
import consulo.util.lang.xml.XmlStringUtil;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author VISTALL
 * @since 2013-10-15
 */
@ExtensionImpl
public class EarlyAccessProgramConfigurable implements ApplicationConfigurable, Configurable.NoScroll {
    private final Map<Class<? extends EarlyAccessProgramDescriptor>, CheckBox> myCheckBoxes = new LinkedHashMap<>();

    private final Application myApplication;

    @Inject
    public EarlyAccessProgramConfigurable(Application application) {
        myApplication = application;
    }

    @Override
    public String getId() {
        return "eap";
    }

    @Override
    public @Nullable String getParentId() {
        return StandardConfigurableIds.GENERAL_GROUP;
    }

    @Override
    public LocalizeValue getDisplayName() {
        return IdeLocalize.eapConfigurableName();
    }

    @Override
    @RequiredUIAccess
    public Component createUIComponent(Disposable parentDisposable) {
        myCheckBoxes.clear();

        List<EarlyAccessProgramDescription> descriptions = myApplication.getExtensionPoint(EarlyAccessProgramDescriptor.class)
            .collectMapped(EarlyAccessProgramDescription::new);
        Collections.sort(descriptions);

        EarlyAccessProgramManager manager = ConfigurableSession.get().getOrCopy(myApplication, EarlyAccessProgramManager.class);

        VerticalLayout programs = VerticalLayout.create(Space.LARGE);
        for (EarlyAccessProgramDescription description : descriptions) {
            programs.add(createProgram(description, manager));
        }

        DockLayout root = DockLayout.create(Space.LARGE);
        root.top(createWarning());
        root.center(ScrollableLayout.create(
            programs,
            ScrollableLayoutOptions.builder().horizontalScrollPolicy(ScrollableLayoutOptions.ScrollPolicy.NEVER).build()
        ));
        return root;
    }

    @RequiredUIAccess
    private Component createProgram(EarlyAccessProgramDescription description, EarlyAccessProgramManager manager) {
        CheckBox checkBox = CheckBox.create(description.name(), manager.getState(description.clazz()));
        checkBox.setEnabled(description.available());
        checkBox.addValueListener(event -> manager.setState(description.clazz(), checkBox.getValueOrError()));
        myCheckBoxes.put(description.clazz(), checkBox);

        DockLayout header = DockLayout.create();
        header.left(checkBox);
        if (description.restartRequired()) {
            Label restartLabel = Label.create(IdeLocalize.eapConfigurableRestartRequired());
            restartLabel.setForegroundColor(ComponentColors.DISABLED_TEXT);
            header.right(restartLabel);
        }

        VerticalLayout program = VerticalLayout.create(Space.SMALL);
        program.add(header);
        if (!description.description().isEmpty()) {
            HtmlLabel text = createText(description.description());
            text.setEnabled(description.available());
            program.add(Indenter.indent(text));
        }
        return program;
    }

    @RequiredUIAccess
    private static Component createWarning() {
        Label icon = Label.create();
        icon.setImage(PlatformIconGroup.generalWarning());

        Card card = Card.create();
        card.addStyle(CardStyle.OUTLINED);
        card.setHeaderPrefix(icon);
        card.setTitle(IdeLocalize.eapConfigurableWarningTitle());
        card.add(createText(IdeLocalize.eapConfigurableWarningText()));
        return card;
    }

    /**
     * A plain text which wraps when the page is narrow.
     */
    @RequiredUIAccess
    private static HtmlLabel createText(LocalizeValue text) {
        return HtmlLabel.create(text.map(value -> XmlStringUtil.escapeString(value).replace("\n", "<br>")));
    }

    @RequiredUIAccess
    @Override
    public void disposeUIResources() {
        myCheckBoxes.clear();
    }

    @RequiredUIAccess
    @Override
    public boolean isModified() {
        EarlyAccessProgramManager manager = EarlyAccessProgramManager.getInstance();
        for (Map.Entry<Class<? extends EarlyAccessProgramDescriptor>, CheckBox> entry : myCheckBoxes.entrySet()) {
            if (entry.getValue().getValueOrError() != manager.getState(entry.getKey())) {
                return true;
            }
        }
        return false;
    }

    @RequiredUIAccess
    @Override
    public void apply() throws ConfigurationException {
        // not need apply - because we already set it via listener, and session will copy it to manager
    }

    @RequiredUIAccess
    @Override
    public void reset() {
        EarlyAccessProgramManager manager = EarlyAccessProgramManager.getInstance();
        myCheckBoxes.forEach((descriptor, checkBox) -> checkBox.setValue(manager.getState(descriptor)));
    }
}
