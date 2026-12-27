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
package consulo.language.editor.impl.internal.inspection.state;

import consulo.application.Application;
import consulo.component.persist.ComponentSerializationUtil;
import consulo.component.persist.StateJsonSerializer;
import consulo.language.editor.inspection.InspectionToolState;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.internal.inspection.DummyInspectionToolState;
import consulo.logging.Logger;
import consulo.util.jdom.JDOMUtil;
import org.jdom.Element;

import java.io.StringReader;
import java.util.Map;
import java.util.TreeMap;

/**
 * Options of an inspection between their own class and the state of a profile.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class InspectionToolOptions {
    private static final Logger LOG = Logger.getInstance(InspectionToolOptions.class);

    private InspectionToolOptions() {
    }

    public static void write(InspectionToolWrapper<?> tool, InspectionToolOptionsState state) {
        InspectionToolState<Object> toolState = tool.getToolState();
        Object options = toolState instanceof DummyInspectionToolState ? null : toolState.getState();
        if (options == null) {
            return;
        }

        StateJsonSerializer serializer = Application.get().getInstance(StateJsonSerializer.class);
        if (serializer.isJsonCapable(options.getClass())) {
            try {
                //noinspection unchecked
                Map<String, Object> tree = (Map<String, Object>) serializer.readTree(serializer.serialize(options));
                state.options = tree == null || tree.isEmpty() ? null : new TreeMap<>(tree);
                return;
            }
            catch (Exception e) {
                LOG.error("Options of the inspection " + tool.getShortName() + " are written as xml", e);
            }
        }

        Element element = InspectionXml.newOptions();
        tool.writeExternal(element);
        state.xml = InspectionXml.writeOptions(element);
    }

    /**
     * The inspection keeps its default options if the ones of the state cannot be read.
     *
     * @return {@code false} if they cannot be read
     */
    public static boolean read(InspectionToolWrapper<?> tool, InspectionToolOptionsState state) {
        InspectionToolState<Object> toolState = tool.getToolState();
        if (toolState instanceof DummyInspectionToolState) {
            return true;
        }

        try {
            if (state.options != null) {
                StateJsonSerializer serializer = Application.get().getInstance(StateJsonSerializer.class);
                Class<Object> optionsClass = ComponentSerializationUtil.getStateClass(toolState.getClass());
                Object options = serializer.deserialize(optionsClass, serializer.writeTree(state.options));
                if (options != null) {
                    toolState.loadState(options);
                }
            }
            else if (state.xml != null) {
                tool.readExternal(JDOMUtil.load(new StringReader(state.xml)));
            }
            return true;
        }
        catch (Exception e) {
            LOG.error("Cannot read options of the inspection " + tool.getShortName(), e);
            return false;
        }
    }
}
