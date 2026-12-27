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
package consulo.language.codeStyle.property;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A list of properties which are declared and saved together. A language has the standard group and usually one of its own.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStylePropertyGroup {
    private final String myId;
    private volatile Map<String, CodeStyleProperty<?>> myProperties = Collections.emptyMap();

    private CodeStylePropertyGroup(String id) {
        myId = id;
    }

    /**
     * @param id the name the values are saved under, never shown to the user
     */
    public static CodeStylePropertyGroup create(String id) {
        return new CodeStylePropertyGroup(id);
    }

    public String getId() {
        return myId;
    }

    public CodeStyleProperty.Builder<Boolean> bool(String name) {
        return new CodeStyleProperty.Builder<>(
            this,
            name,
            CodeStyleProperty.Kind.BOOLEAN,
            false,
            CodeStylePropertyGroup::parseBoolean,
            String::valueOf
        );
    }

    public CodeStyleProperty.Builder<Integer> integer(String name, int min, int max) {
        return new CodeStyleProperty.Builder<>(
            this,
            name,
            CodeStyleProperty.Kind.INTEGER,
            min,
            text -> parseInteger(text, min, max),
            String::valueOf
        ).range(min, max);
    }

    public <T> CodeStyleProperty.Builder<T> choice(String name, List<CodeStyleChoice<T>> choices) {
        return new CodeStyleProperty.Builder<>(
            this,
            name,
            CodeStyleProperty.Kind.CHOICE,
            choices.getFirst().value(),
            text -> parseChoice(text, choices),
            value -> choiceToText(value, choices)
        ).choices(choices);
    }

    public CodeStyleProperty.Builder<String> string(String name) {
        return new CodeStyleProperty.Builder<>(this, name, CodeStyleProperty.Kind.STRING, "", text -> text, value -> value);
    }

    /**
     * Several short texts, like the names of tags. They are saved with commas between them.
     */
    public CodeStyleProperty.Builder<List<String>> list(String name) {
        return new CodeStyleProperty.Builder<>(
            this,
            name,
            CodeStyleProperty.Kind.LIST,
            List.of(),
            CodeStylePropertyGroup::parseList,
            values -> String.join(",", values)
        );
    }

    /**
     * A property of an own type. The page of the settings has no field for it, it is only kept and saved.
     *
     * @param reader makes the value of a text, {@code null} if the text does not fit
     */
    public <T> CodeStyleProperty.Builder<T> value(
        String name,
        T defaultValue,
        Function<String, @Nullable T> reader,
        Function<T, String> writer
    ) {
        return new CodeStyleProperty.Builder<>(this, name, CodeStyleProperty.Kind.VALUE, defaultValue, reader, writer);
    }

    public Collection<CodeStyleProperty<?>> getProperties() {
        return myProperties.values();
    }

    public @Nullable CodeStyleProperty<?> findProperty(String name) {
        return myProperties.get(name);
    }

    /**
     * @param externalName the name in the keys of {@code .editorconfig}
     */
    public @Nullable CodeStyleProperty<?> findByExternalName(String externalName) {
        for (CodeStyleProperty<?> property : myProperties.values()) {
            if (property.getExternalName().equals(externalName)) {
                return property;
            }
        }
        return null;
    }

    synchronized void register(CodeStyleProperty<?> property) {
        Map<String, CodeStyleProperty<?>> properties = new LinkedHashMap<>(myProperties);
        if (properties.put(property.getName(), property) != null) {
            throw new IllegalArgumentException("Property " + property.getName() + " is declared twice in " + myId);
        }
        myProperties = Collections.unmodifiableMap(properties);
    }

    private static List<String> parseList(String text) {
        return Arrays.stream(text.split(",")).map(String::trim).filter(value -> !value.isEmpty()).toList();
    }

    private static @Nullable Boolean parseBoolean(String text) {
        return switch (text) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> null;
        };
    }

    private static @Nullable Integer parseInteger(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text);
            return value < min || value > max ? null : Integer.valueOf(value);
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private static <T> @Nullable T parseChoice(String text, List<CodeStyleChoice<T>> choices) {
        for (CodeStyleChoice<T> choice : choices) {
            if (choice.text().equals(text) || choice.oldTexts().contains(text)) {
                return choice.value();
            }
        }
        return null;
    }

    private static <T> String choiceToText(T value, List<CodeStyleChoice<T>> choices) {
        for (CodeStyleChoice<T> choice : choices) {
            if (choice.value().equals(value)) {
                return choice.text();
            }
        }
        throw new IllegalArgumentException("Not a value of the property: " + value);
    }

    @Override
    public String toString() {
        return myId;
    }
}
