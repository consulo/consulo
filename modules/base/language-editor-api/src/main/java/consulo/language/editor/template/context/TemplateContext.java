/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package consulo.language.editor.template.context;

import consulo.application.Application;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import org.jdom.Element;

import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class TemplateContext {
    private final Map<String, Boolean> myContextStates = new LinkedHashMap<>();

    public TemplateContext createCopy() {
        TemplateContext cloneResult = new TemplateContext();
        cloneResult.myContextStates.putAll(myContextStates);
        return cloneResult;
    }

    public Map<TemplateContextType, Boolean> getDifference(@Nullable TemplateContext defaultContext) {
        Map<TemplateContextType, Boolean> result = new LinkedHashMap<>();
        synchronized (myContextStates) {
            //noinspection NestedSynchronizedStatement
            synchronized (defaultContext == null ? myContextStates : defaultContext.myContextStates) {
                Application.get().getExtensionPoint(TemplateContextType.class).forEach(contextType -> {
                    String context = contextType.getContextId();
                    Boolean myStateInContext = myContextStates.get(context);
                    if (myStateInContext != null) {
                        if (differsFromDefault(defaultContext, contextType, myStateInContext)) {
                            result.put(contextType, myStateInContext);
                        }
                    }
                    else if (defaultContext != null) {
                        // the default would set its own state when the template is loaded
                        Boolean defaultState = defaultContext.isEnabledBare(contextType);
                        boolean enabled = isEnabledByBase(contextType);
                        if (defaultState != null && defaultState != enabled) {
                            result.put(contextType, enabled);
                        }
                    }
                });
            }
        }
        return result;
    }

    /**
     * @return the states of the contexts whose plugins are not loaded, they are kept until the plugins are back
     */
    private Map<String, Boolean> getUnknownStates() {
        Map<String, Boolean> unknown;
        synchronized (myContextStates) {
            unknown = new LinkedHashMap<>(myContextStates);
        }
        Application.get().getExtensionPoint(TemplateContextType.class).forEach(contextType -> unknown.remove(contextType.getContextId()));
        return unknown;
    }

    /**
     * @return whether nothing has to be written for this context when the default is known
     */
    public boolean isSameAsDefault(TemplateContext defaultContext) {
        return getDifference(defaultContext).isEmpty() && getUnknownStates().isEmpty();
    }

    private boolean differsFromDefault(@Nullable TemplateContext defaultContext, TemplateContextType contextType, boolean myStateInContext) {
        if (defaultContext == null) {
            return true;
        }
        Boolean defaultStateInContext = defaultContext.isEnabledBare(contextType);
        // a state which would be inherited anyway says nothing new
        return myStateInContext != (defaultStateInContext == null ? isEnabledByBase(contextType) : defaultStateInContext);
    }

    private boolean isEnabledByBase(TemplateContextType contextType) {
        TemplateContextType baseContextType = contextType.getBaseContextType();
        return baseContextType != null && !(baseContextType instanceof EverywhereContextType) && isEnabled(baseContextType);
    }

    public boolean isEnabled(TemplateContextType contextType) {
        Boolean storedValue = isEnabledBare(contextType);
        return storedValue == null ? isEnabledByBase(contextType) : storedValue;
    }

    private @Nullable Boolean isEnabledBare(TemplateContextType contextType) {
        synchronized (myContextStates) {
            return myContextStates.get(contextType.getContextId());
        }
    }

    public void setEnabled(TemplateContextType contextType, boolean value) {
        synchronized (myContextStates) {
            myContextStates.put(contextType.getContextId(), value);
        }
    }

    public void setDefaultContext(TemplateContext defContext) {
        Map<String, Boolean> copy = new HashMap<>(myContextStates);
        myContextStates.clear();
        myContextStates.putAll(defContext.myContextStates);
        myContextStates.putAll(copy);
    }

    public void readTemplateContext(Element element) throws InvalidDataException {
        List options = element.getChildren("option");
        for (Object e : options) {
            if (e instanceof Element option) {
                String name = option.getAttributeValue("name");
                String value = option.getAttributeValue("value");
                if (name != null && value != null) {
                    myContextStates.put(name, Boolean.parseBoolean(value));
                }
            }
        }
    }

    public void writeTemplateContext(Element element, @Nullable TemplateContext defaultContext) throws WriteExternalException {
        Map<String, Boolean> states = new LinkedHashMap<>();
        getDifference(defaultContext).forEach((type, state) -> states.put(type.getContextId(), state));
        states.putAll(getUnknownStates());

        states.forEach((id, state) -> {
            Element optionElement = new Element("option");
            optionElement.setAttribute("name", id);
            optionElement.setAttribute("value", state.toString());
            element.addContent(optionElement);
        });
    }
}
