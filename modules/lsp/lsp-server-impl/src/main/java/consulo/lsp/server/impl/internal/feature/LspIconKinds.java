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
package consulo.lsp.server.impl.internal.feature;

import consulo.lsp.server.impl.internal.protocol.SymbolIconInfo;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An element says what it is through its icon, in every language alike. This reads that back: the kind of completion
 * item an icon stands for, judged by the name of the icon whatever library it is from.
 *
 * @author VISTALL
 * @since 2026-11-29
 */
public final class LspIconKinds {
    private static final int METHOD = 2;
    private static final int FUNCTION = 3;
    private static final int CONSTRUCTOR = 4;
    private static final int FIELD = 5;
    private static final int VARIABLE = 6;
    private static final int CLASS = 7;
    private static final int INTERFACE = 8;
    private static final int MODULE = 9;
    private static final int PROPERTY = 10;
    private static final int ENUM = 13;
    public static final int TEXT = 1;
    public static final int KEYWORD = 14;
    public static final int SNIPPET = 15;
    public static final int COLOR = 16;
    private static final int FILE = 17;
    private static final int FOLDER = 19;
    private static final int ENUM_MEMBER = 20;
    private static final int CONSTANT = 21;
    private static final int STRUCT = 22;
    private static final int TYPE_PARAMETER = 25;

    private static final String PLATFORM_GROUP = "consulo.platform.base.PlatformIconGroup";

    private static final Map<String, Integer> NAME_TO_KIND = new LinkedHashMap<>();
    private static final Map<String, String> SYMBOL_TO_ICON = new LinkedHashMap<>();

    static {
        NAME_TO_KIND.put("constructor", CONSTRUCTOR);
        NAME_TO_KIND.put("enummember", ENUM_MEMBER);
        NAME_TO_KIND.put("enumconstant", ENUM_MEMBER);
        NAME_TO_KIND.put("typeparameter", TYPE_PARAMETER);
        NAME_TO_KIND.put("interface", INTERFACE);
        NAME_TO_KIND.put("annotation", INTERFACE);
        NAME_TO_KIND.put("trait", INTERFACE);
        NAME_TO_KIND.put("struct", STRUCT);
        NAME_TO_KIND.put("enum", ENUM);
        NAME_TO_KIND.put("class", CLASS);
        NAME_TO_KIND.put("method", METHOD);
        NAME_TO_KIND.put("function", FUNCTION);
        NAME_TO_KIND.put("lambda", FUNCTION);
        NAME_TO_KIND.put("constant", CONSTANT);
        NAME_TO_KIND.put("field", FIELD);
        NAME_TO_KIND.put("parameter", VARIABLE);
        NAME_TO_KIND.put("variable", VARIABLE);
        NAME_TO_KIND.put("property", PROPERTY);
        NAME_TO_KIND.put("attribute", PROPERTY);
        NAME_TO_KIND.put("tag", PROPERTY);
        NAME_TO_KIND.put("keyword", KEYWORD);
        NAME_TO_KIND.put("package", MODULE);
        NAME_TO_KIND.put("namespace", MODULE);
        NAME_TO_KIND.put("module", MODULE);
        NAME_TO_KIND.put("folder", FOLDER);
        NAME_TO_KIND.put("directory", FOLDER);
        NAME_TO_KIND.put("file", FILE);

        SYMBOL_TO_ICON.put("symbol-method", "method");
        SYMBOL_TO_ICON.put("symbol-function", "function");
        SYMBOL_TO_ICON.put("symbol-constructor", "method");
        SYMBOL_TO_ICON.put("symbol-field", "field");
        SYMBOL_TO_ICON.put("symbol-variable", "variable");
        SYMBOL_TO_ICON.put("symbol-class", "class");
        SYMBOL_TO_ICON.put("symbol-interface", "interface");
        SYMBOL_TO_ICON.put("symbol-module", "module");
        SYMBOL_TO_ICON.put("symbol-namespace", "namespace");
        SYMBOL_TO_ICON.put("symbol-package", "package");
        SYMBOL_TO_ICON.put("symbol-property", "property");
        SYMBOL_TO_ICON.put("symbol-enum", "enum");
        SYMBOL_TO_ICON.put("symbol-enum-member", "field");
        SYMBOL_TO_ICON.put("symbol-constant", "constant");
        SYMBOL_TO_ICON.put("symbol-struct", "struct");
        SYMBOL_TO_ICON.put("symbol-event", "event");
        SYMBOL_TO_ICON.put("symbol-parameter", "parameter");
        SYMBOL_TO_ICON.put("symbol-type-parameter", "type");
    }

    /**
     * @param key the group and the id of an icon, joined by {@code @}
     * @return the SymbolKind of the protocol for the icon - its numbers are not the ones of CompletionItemKind
     */
    public static @Nullable Integer toSymbolKind(@Nullable String key) {
        Integer kind = toKind(key);
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case FILE -> 1;
            case MODULE -> 2;
            case FOLDER -> 4;
            case CLASS -> 5;
            case METHOD -> 6;
            case PROPERTY -> 7;
            case FIELD -> 8;
            case CONSTRUCTOR -> 9;
            case ENUM -> 10;
            case INTERFACE -> 11;
            case FUNCTION -> 12;
            case VARIABLE -> 13;
            case CONSTANT -> 14;
            case KEYWORD -> 20;
            case ENUM_MEMBER -> 22;
            case STRUCT -> 23;
            case TYPE_PARAMETER -> 26;
            default -> null;
        };
    }

    /**
     * @param key the group and the id of an icon, joined by {@code @}, or the key of an icon composed of others
     */
    public static @Nullable Integer toKind(@Nullable String key) {
        String base = baseKey(key);
        if (base == null) {
            return null;
        }

        String imageId = base.substring(base.indexOf('@') + 1).toLowerCase(Locale.ROOT);
        String name = imageId.substring(imageId.lastIndexOf('.') + 1);
        for (Map.Entry<String, Integer> entry : NAME_TO_KIND.entrySet()) {
            if (name.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * @return the icon an icon composed of others is built on - the first of a library in its key - or the key itself
     */
    private static @Nullable String baseKey(@Nullable String key) {
        if (key == null) {
            return null;
        }
        for (String part : key.split("[\\[\\],]")) {
            if (part.indexOf('@') > 0) {
                return part;
            }
        }
        return null;
    }

    /**
     * @return the symbol kinds of the client, each with the key of the platform icon for that kind of element
     */
    public static List<SymbolIconInfo> getSymbolIcons() {
        List<SymbolIconInfo> result = new ArrayList<>(SYMBOL_TO_ICON.size());
        for (Map.Entry<String, String> entry : SYMBOL_TO_ICON.entrySet()) {
            result.add(new SymbolIconInfo(entry.getKey(), PLATFORM_GROUP + "@nodes." + entry.getValue()));
        }
        return result;
    }

    private LspIconKinds() {
    }
}
