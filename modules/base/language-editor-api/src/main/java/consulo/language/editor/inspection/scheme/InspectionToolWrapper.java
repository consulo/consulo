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
package consulo.language.editor.inspection.scheme;

import consulo.annotation.DeprecationInfo;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.persist.ComponentSerializationUtil;
import consulo.language.Language;
import consulo.language.editor.inspection.CleanupLocalInspectionTool;
import consulo.language.editor.inspection.GlobalInspectionContext;
import consulo.language.editor.inspection.InspectionTool;
import consulo.language.editor.inspection.InspectionToolState;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.internal.inspection.DummyInspectionToolState;
import consulo.language.editor.rawHighlight.HighlightDisplayKey;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.io.ResourceUtil;
import consulo.util.jdom.JDOMUtil;
import consulo.util.xml.serializer.SkipDefaultValuesSerializationFilters;
import consulo.util.xml.serializer.XmlSerializer;
import org.jdom.Attribute;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URL;

/**
 * @author Dmitry Avdeev
 * @since 2011-09-28
 */
public abstract class InspectionToolWrapper<T extends InspectionTool> {
    private static final Logger LOG = Logger.getInstance(InspectionToolWrapper.class);
    private static final SkipDefaultValuesSerializationFilters ourFilter = new SkipDefaultValuesSerializationFilters();

    protected final T myTool;
    
    private final HighlightDisplayKey myHighlightDisplayKey;
    // created on first use; the passes, the settings UI and a save may ask for it at once and must all get one object
    protected volatile @Nullable InspectionToolState<Object> myStateProvider;

    protected InspectionToolWrapper(T tool, HighlightDisplayKey highlightDisplayKey) {
        myTool = tool;
        myHighlightDisplayKey = highlightDisplayKey;
    }

    protected InspectionToolWrapper(InspectionToolWrapper<T> other) {
        myTool = other.myTool;
        myHighlightDisplayKey = other.myHighlightDisplayKey;

        // Reset state - it will be initialized again and loaded
        myStateProvider = null;
    }

    public HighlightDisplayKey getHighlightDisplayKey() {
        return myHighlightDisplayKey;
    }

    public void readExternal(Element element) {
        InspectionToolState<Object> provider = getToolState();
        if (provider instanceof DummyInspectionToolState) {
            return;
        }

        Class<Object> stateClass = ComponentSerializationUtil.getStateClass(provider.getClass());

        Object o = XmlSerializer.deserialize(element, stateClass);
        if (o != null) {
            provider.loadState(o);
        }
    }

    public void writeExternal(Element element) {
        InspectionToolState provider = getToolState();
        if (provider instanceof DummyInspectionToolState) {
            return;
        }

        Object state = provider.getState();
        if (state != null) {
            Element serializeElement = XmlSerializer.serialize(state, ourFilter);

            if (!JDOMUtil.isEmpty(serializeElement)) {
                for (Attribute attribute : serializeElement.getAttributes()) {
                    element.setAttribute(attribute.clone());
                }

                for (Element child : serializeElement.getChildren()) {
                    element.addContent(child.clone());
                }
            }
        }
    }

    public void initialize(GlobalInspectionContext context) {
    }

    public abstract InspectionToolWrapper<T> createCopy();

    @SuppressWarnings("unchecked")
    public InspectionToolState<Object> getToolState() {
        InspectionToolState<Object> provider = myStateProvider;
        if (provider == null) {
            synchronized (this) {
                provider = myStateProvider;
                if (provider == null) {
                    provider = (InspectionToolState<Object>) myTool.createStateProvider();
                    myStateProvider = provider;
                }
            }
        }
        return provider;
    }

    public Object getState() {
        return getToolState().getState();
    }

    public T getTool() {
        return myTool;
    }

    public boolean isInitialized() {
        // deprecated?
        return true;
    }

    public @Nullable Language getLanguage() {
        return getTool().getLanguage();
    }

    public boolean isCleanupTool() {
        return getTool() instanceof CleanupLocalInspectionTool;
    }

    public String getShortName() {
        return getTool().getShortName();
    }

    public @Nullable TextAttributesKey getDefaultEditorAttributes() {
        return getTool().getEditorAttributesKey();
    }

    public LocalizeValue getDisplayName() {
        return getTool().getDisplayName();
    }

    @Deprecated
    @DeprecationInfo("Use #getJoinedGroupPath()")
    public LocalizeValue getGroupDisplayName() {
        return getTool().getGroupDisplayName();
    }

    public boolean isEnabledByDefault() {
        return getTool().isEnabledByDefault();
    }

    public HighlightDisplayLevel getDefaultLevel() {
        return getTool().getDefaultLevel();
    }

    public LocalizeValue[] getGroupPath() {
        return getTool().getGroupPath();
    }

    public LocalizeValue getJoinedGroupPath() {
        LocalizeValue[] groupPath = getGroupPath();
        if (groupPath.length == 0) {
            return InspectionLocalize.inspectionGeneralToolsGroupName();
        }
        return LocalizeValue.join("/", groupPath);
    }

    public String loadDescription() {
        LocalizeValue descriptionValue = getTool().getDescription();
        if (descriptionValue.isNotEmpty()) {
            return descriptionValue.get();
        }

        String description = getTool().getStaticDescription();
        if (description != null) {
            return description;
        }
        try {
            URL descriptionUrl = getDescriptionUrl();
            if (descriptionUrl == null) {
                return null;
            }
            return ResourceUtil.loadText(descriptionUrl);
        }
        catch (IOException ignored) {
        }

        return getTool().loadDescription();
    }

    protected URL getDescriptionUrl() {
        return superGetDescriptionUrl();
    }

    protected @Nullable URL superGetDescriptionUrl() {
        String fileName = getDescriptionFileName();
        return ResourceUtil.getResource(getDescriptionContextClass(), "/inspectionDescriptions", fileName);
    }

    public String getDescriptionFileName() {
        return getShortName() + ".html";
    }

    public final String getFolderName() {
        return getShortName();
    }

    public Class<? extends InspectionTool> getDescriptionContextClass() {
        return getTool().getClass();
    }

    public String getMainToolId() {
        return getTool().getMainToolId();
    }

    @Override
    public String toString() {
        return getShortName();
    }

    public void cleanup(Project project) {
        T tool = myTool;
        tool.cleanup(project);
    }

    public abstract JobDescriptor[] getJobDescriptors(GlobalInspectionContext context);
}
