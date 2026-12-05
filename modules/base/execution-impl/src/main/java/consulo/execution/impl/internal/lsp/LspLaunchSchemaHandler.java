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
package consulo.execution.impl.internal.lsp;

import consulo.annotation.component.ExtensionImpl;
import consulo.component.persist.StateJsonSerializer;
import consulo.execution.BeforeRunFragment;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.configuration.ConfigurationFactory;
import consulo.execution.configuration.ConfigurationType;
import consulo.execution.configuration.RunConfiguration;
import consulo.execution.configuration.RunConfigurationBase;
import consulo.execution.configuration.fragment.RunConfigurationFragment;
import consulo.execution.impl.internal.configuration.RunManagerImpl;
import consulo.lsp.server.LspActions;
import consulo.lsp.server.LspMethodHandler;
import consulo.lsp.server.LspRequestContext;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * {@code consulo/launch/schema}: the JSON schema of the launches of Consulo in {@code launch.json} - which run types there are,
 * and for each the options of its options class and the fragments which apply to it, as their state classes bind them. The
 * client puts it over the file, so what can be written there depends on the run type written.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class LspLaunchSchemaHandler implements LspMethodHandler<RunLaunchParams> {
    private static final int MAX_DEPTH = 4;

    @Override
    public String getMethod() {
        return "consulo/launch/schema";
    }

    @Override
    public Class<RunLaunchParams> getParamsClass() {
        return RunLaunchParams.class;
    }

    @Override
    public CompletableFuture<?> handle(LspRequestContext context, RunLaunchParams params) {
        Project project = context.findProject(params.uri);
        if (project == null) {
            return CompletableFuture.completedFuture(null);
        }
        return LspActions.run(project, Coroutine.first(UIAction.<Object, Map<String, Object>>apply(ignored -> schema(project))));
    }

    @RequiredUIAccess
    private static Map<String, Object> schema(Project project) {
        RunManagerImpl runManager = RunManagerImpl.getInstanceImpl(project);
        StateJsonSerializer serializer = project.getApplication().getInstance(StateJsonSerializer.class);
        List<RunConfigurationFragment> fragments = project.getApplication().getExtensionPoint(RunConfigurationFragment.class).getExtensionList();

        List<Object> runTypes = new ArrayList<>();
        List<Object> runTypeDescriptions = new ArrayList<>();
        List<Object> rules = new ArrayList<>();
        for (ConfigurationType type : runManager.getConfigurationFactories(false)) {
            runTypes.add(type.getId());
            runTypeDescriptions.add(type.getDisplayName().get());

            ConfigurationFactory[] factories = type.getConfigurationFactories();
            List<Object> factoryIds = new ArrayList<>();
            for (ConfigurationFactory factory : factories) {
                factoryIds.add(factory.getId());
            }
            for (ConfigurationFactory factory : factories) {
                Map<String, Object> rule = rule(runManager, serializer, fragments, type, factory, factories.length > 1 ? factoryIds : null);
                if (rule != null) {
                    rules.add(rule);
                }
            }
        }

        Map<String, Object> runType = new LinkedHashMap<>();
        runType.put("enum", runTypes);
        runType.put("enumDescriptions", runTypeDescriptions);
        Map<String, Object> consuloLaunch = new LinkedHashMap<>();
        consuloLaunch.put("if", Map.of("properties", Map.of("type", Map.of("const", LspLaunchEntries.LAUNCH_TYPE)), "required", List.of("type")));
        Map<String, Object> consuloProperties = new LinkedHashMap<>();
        consuloProperties.put("runType", runType);
        consuloProperties.put("beforeRun", beforeRunSchema(project, serializer));
        consuloLaunch.put("then", Map.of("properties", consuloProperties));
        rules.add(0, consuloLaunch);

        Map<String, Object> items = new LinkedHashMap<>();
        items.put("allOf", rules);
        Map<String, Object> configurations = new LinkedHashMap<>();
        configurations.put("type", "array");
        configurations.put("items", items);

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", "http://json-schema.org/draft-07/schema#");
        schema.put("properties", Map.of("configurations", configurations));
        return schema;
    }

    /**
     * @return what an entry of the run type, made by the factory, may hold - or null when its options are not bound to JSON
     */
    @RequiredUIAccess
    @SuppressWarnings("unchecked")
    private static @Nullable Map<String, Object> rule(
        RunManagerImpl runManager,
        StateJsonSerializer serializer,
        List<RunConfigurationFragment> fragments,
        ConfigurationType type,
        ConfigurationFactory factory,
        @Nullable List<Object> factoryIds
    ) {
        RunnerAndConfigurationSettings template = runManager.getConfigurationTemplate(factory);
        RunConfiguration configuration = template.getConfiguration();

        Map<String, Object> properties = new LinkedHashMap<>();
        // the options only where they are bound to JSON: a type which keeps them as XML is run from its place instead
        if (configuration instanceof RunConfigurationBase base && serializer.isJsonCapable(base.getOptions().getClass())) {
            Object options = base.getOptions();
            properties.put("options", objectSchema(options.getClass(), options, 0));
        }

        Map<String, Object> fragmentProperties = new LinkedHashMap<>();
        for (RunConfigurationFragment fragment : fragments) {
            Class<?> stateClass = fragment.getStateClass();
            if (stateClass == null || !serializer.isJsonCapable(stateClass) || !fragment.isApplicable(configuration)) {
                continue;
            }
            Map<String, Object> fragmentSchema = objectSchema(stateClass, newInstance(stateClass), 0);
            fragmentSchema.put("description", fragment.getName().get());
            fragmentProperties.put(fragment.getId(), fragmentSchema);
        }
        if (!fragmentProperties.isEmpty()) {
            Map<String, Object> fragmentsSchema = new LinkedHashMap<>();
            fragmentsSchema.put("type", "object");
            fragmentsSchema.put("properties", fragmentProperties);
            properties.put("fragments", fragmentsSchema);
        }
        if (factoryIds != null) {
            properties.put("factory", Map.of("enum", factoryIds));
        }
        if (properties.isEmpty()) {
            return null;
        }

        Map<String, Object> condition = new LinkedHashMap<>();
        Map<String, Object> conditionProperties = new LinkedHashMap<>();
        conditionProperties.put("type", Map.of("const", LspLaunchEntries.LAUNCH_TYPE));
        conditionProperties.put("runType", Map.of("const", type.getId()));
        List<Object> required = new ArrayList<>(List.of("type", "runType"));
        if (factoryIds != null) {
            conditionProperties.put("factory", Map.of("const", factory.getId()));
            required.add("factory");
        }
        condition.put("properties", conditionProperties);
        condition.put("required", required);

        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("if", condition);
        rule.put("then", Map.of("properties", properties));
        return rule;
    }

    /**
     * The steps before a run: each names its step by id, and its state is what the state class of that step binds.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> beforeRunSchema(Project project, StateJsonSerializer serializer) {
        List<Object> ids = new ArrayList<>();
        List<Object> names = new ArrayList<>();
        List<Object> states = new ArrayList<>();
        for (BeforeRunFragment<?> fragment : (List<BeforeRunFragment<?>>) (List<?>) project.getExtensionPoint(BeforeRunFragment.class).getExtensionList()) {
            ids.add(fragment.getId());
            names.add(fragment.getName().get());

            Class<?> stateClass = fragment.getStateClass();
            if (stateClass == null || !serializer.isJsonCapable(stateClass)) {
                continue;
            }
            Map<String, Object> state = new LinkedHashMap<>();
            state.put("if", Map.of("properties", Map.of("id", Map.of("const", fragment.getId())), "required", List.of("id")));
            state.put("then", Map.of("properties", Map.of("state", objectSchema(stateClass, null, 0))));
            states.add(state);
        }

        Map<String, Object> id = new LinkedHashMap<>();
        id.put("enum", ids);
        id.put("enumDescriptions", names);

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", "object");
        item.put("properties", Map.of("id", id, "state", Map.of("type", "object")));
        item.put("required", List.of("id"));
        if (!states.isEmpty()) {
            item.put("allOf", states);
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "array");
        schema.put("items", item);
        return schema;
    }

    /**
     * The schema of a bound class: its bean properties - a getter with its setter - as the JSON binding names them.
     */
    private static Map<String, Object> objectSchema(Class<?> type, @Nullable Object defaults, int depth) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (Method getter : type.getMethods()) {
            String property = propertyName(getter);
            if (property == null || Modifier.isStatic(getter.getModifiers()) || findSetter(type, property, getter.getReturnType()) == null) {
                continue;
            }
            Map<String, Object> schema = valueSchema(getter.getGenericReturnType(), depth);
            if (schema == null) {
                continue;
            }
            Object value = defaults == null ? null : invoke(getter, defaults);
            if (value instanceof String || value instanceof Boolean || value instanceof Number) {
                schema.put("default", value);
            }
            else if (value instanceof Enum<?> constant) {
                schema.put("default", constant.name());
            }
            properties.put(property, schema);
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        return schema;
    }

    private static @Nullable Map<String, Object> valueSchema(Type type, int depth) {
        Class<?> raw = rawClass(type);
        if (raw == null) {
            return null;
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        if (raw == String.class) {
            schema.put("type", "string");
        }
        else if (raw == boolean.class || raw == Boolean.class) {
            schema.put("type", "boolean");
        }
        else if (raw == int.class || raw == long.class || raw == short.class || raw == Integer.class || raw == Long.class || raw == Short.class) {
            schema.put("type", "integer");
        }
        else if (raw == double.class || raw == float.class || raw == Double.class || raw == Float.class) {
            schema.put("type", "number");
        }
        else if (raw.isEnum()) {
            List<Object> names = new ArrayList<>();
            for (Object constant : raw.getEnumConstants()) {
                names.add(((Enum<?>) constant).name());
            }
            schema.put("enum", names);
        }
        else if (Map.class.isAssignableFrom(raw)) {
            schema.put("type", "object");
            Map<String, Object> values = type instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length == 2
                ? valueSchema(parameterized.getActualTypeArguments()[1], depth + 1)
                : null;
            if (values != null) {
                schema.put("additionalProperties", values);
            }
        }
        else if (Collection.class.isAssignableFrom(raw) || raw.isArray()) {
            schema.put("type", "array");
            Type item = raw.isArray()
                ? raw.getComponentType()
                : type instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments().length == 1
                ? parameterized.getActualTypeArguments()[0]
                : null;
            Map<String, Object> items = item == null ? null : valueSchema(item, depth + 1);
            if (items != null) {
                schema.put("items", items);
            }
        }
        else if (depth < MAX_DEPTH && !raw.isPrimitive() && !raw.getName().startsWith("java.")) {
            return objectSchema(raw, null, depth + 1);
        }
        else {
            return null;
        }
        return schema;
    }

    private static @Nullable Class<?> rawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> clazz) {
            return clazz;
        }
        return null;
    }

    private static @Nullable String propertyName(Method method) {
        if (method.getParameterCount() != 0 || method.getDeclaringClass() == Object.class) {
            return null;
        }
        String name = method.getName();
        String property;
        if (name.startsWith("get") && name.length() > 3) {
            property = name.substring(3);
        }
        else if (name.startsWith("is") && name.length() > 2 && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
            property = name.substring(2);
        }
        else {
            return null;
        }
        return Character.toLowerCase(property.charAt(0)) + property.substring(1);
    }

    private static @Nullable Method findSetter(Class<?> type, String property, Class<?> valueType) {
        String name = "set" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == 1 && method.getParameterTypes()[0].isAssignableFrom(valueType)) {
                return method;
            }
        }
        return null;
    }

    private static @Nullable Object invoke(Method getter, Object target) {
        try {
            return getter.invoke(target);
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable Object newInstance(Class<?> type) {
        try {
            return type.getDeclaredConstructor().newInstance();
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
