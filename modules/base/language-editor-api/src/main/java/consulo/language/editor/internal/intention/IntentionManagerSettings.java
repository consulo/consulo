/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.editor.internal.intention;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.language.Language;
import consulo.language.editor.inspection.InspectionTool;
import consulo.language.editor.intention.IntentionTool;
import consulo.localize.LocalizeValue;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.regex.Pattern;

/**
 * @author mike
 * @since 2002-08-23
 */
@Singleton
@State(name = "IntentionManagerSettings", storages = @Storage("intentionSettings.xml"))
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
public class IntentionManagerSettings implements PersistentStateComponent<Element> {
    private final Set<String> myIgnoredActions = new ConcurrentSkipListSet<>();
    private final Application myApplication;

    private static final String IGNORE_ACTION_TAG = "ignoreAction";
    private static final String NAME_ATT = "name";
    public static final Pattern HTML_PATTERN = Pattern.compile("<[^<>]*>");

    public static IntentionManagerSettings getInstance() {
        return Application.get().getInstance(IntentionManagerSettings.class);
    }

    @Inject
    public IntentionManagerSettings(Application application) {
        myApplication = application;
    }

    public boolean isShowLightBulb(IntentionItem item) {
        return !(item.getOriginal() instanceof IntentionToolItem toolItem) || isEnabled(toolItem.getTool());
    }

    @Override
    public void loadState(Element element) {
        myIgnoredActions.clear();
        List<Element> children = element.getChildren(IGNORE_ACTION_TAG);
        for (Element e : children) {
            myIgnoredActions.add(e.getAttributeValue(NAME_ATT));
        }
    }

    @Override
    public Element getState() {
        Element element = new Element("state");
        for (String name : myIgnoredActions) {
            element.addContent(new Element(IGNORE_ACTION_TAG).setAttribute(NAME_ATT, name));
        }
        return element;
    }

    public List<IntentionTool> getTools() {
        return myApplication.getExtensionList(IntentionTool.class);
    }

    public boolean isEnabled(IntentionTool tool) {
        return !myIgnoredActions.contains(tool.getId());
    }

    public void setEnabled(IntentionTool tool, boolean enabled) {
        if (enabled) {
            myIgnoredActions.remove(tool.getId());
        }
        else {
            myIgnoredActions.add(tool.getId());
        }
    }

    /**
     * @return the levels of the tool in the settings: the language, or the general group, and the group path of the tool
     */
    public static List<LocalizeValue> getFullGroupPath(IntentionTool tool) {
        Language language = tool.getLanguage();
        List<LocalizeValue> result = new ArrayList<>();
        result.add(language == null ? InspectionTool.getGeneralGroupName() : language.getDisplayName());
        Collections.addAll(result, tool.getGroupPath());
        return result;
    }
}
