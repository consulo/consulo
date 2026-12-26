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
package consulo.it.codeStyle;

import consulo.it.HeadlessApplicationExtension;
import consulo.language.codeStyle.BraceStyle;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings;
import consulo.language.codeStyle.CommonCodeStyleSettings.IndentOptions;
import consulo.language.codeStyle.ForceBraces;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleChoice;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.sandboxPlugin.lang.SandLanguage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every standard option of the old settings has a property which says the same.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class StandardCodeStyleTest {
    /**
     * Belongs to the arrangement, which has no properties yet.
     */
    private static final Set<String> NOT_DESCRIBED = Set.of("FORCE_REARRANGE_MODE");

    /**
     * Inherited from the general settings, the old ones have a number for "not set".
     */
    private static final Set<String> INHERITED = Set.of("RIGHT_MARGIN", "WRAP_ON_TYPING");

    @Test
    public void everyOptionHasProperty() throws Exception {
        CommonCodeStyleSettings defaults = new CommonCodeStyleSettings(SandLanguage.INSTANCE);
        List<Field> fields = getOptions(CommonCodeStyleSettings.class);
        assertThat(fields).hasSizeGreaterThan(160);
        for (Field field : fields) {
            CodeStyleProperty<?> property = StandardCodeStyle.GROUP.findProperty(field.getName());
            assertThat(property).as(field.getName()).isNotNull();
            assertThat(property.getTitle().isNotEmpty()).as(field.getName()).isTrue();
            if (!INHERITED.contains(field.getName())) {
                assertThat(toOldValue(property.getDefaultValue())).as(field.getName()).isEqualTo(field.get(defaults));
            }
        }
    }

    @Test
    public void everyIndentHasProperty() throws Exception {
        IndentOptions defaults = new IndentOptions();
        for (Field field : getOptions(IndentOptions.class)) {
            // reserved ones, nothing reads them
            if (field.getName().endsWith("_INDENT")) {
                continue;
            }
            CodeStyleProperty<?> property = StandardCodeStyle.GROUP.findProperty(field.getName());
            assertThat(property).as(field.getName()).isNotNull();
            assertThat(property.getDefaultValue()).as(field.getName()).isEqualTo(field.get(defaults));
        }
    }

    /**
     * The formatter of the platform reads the old settings.
     */
    @Test
    public void everyChangeReachesOldSettings() throws Exception {
        for (Field field : getOptions(CommonCodeStyleSettings.class)) {
            CodeStyleProperty<?> property = StandardCodeStyle.GROUP.findProperty(field.getName());
            CodeStyleSettings settings = new CodeStyleSettings();
            Object value = setOtherValue(settings.getValues(SandLanguage.INSTANCE), property);
            assertThat(field.get(settings.getCommonSettings(SandLanguage.INSTANCE))).as(field.getName()).isEqualTo(toOldValue(value));
        }
    }

    /**
     * What the old pages have written is understood, and the text of a value is read back.
     */
    @Test
    public void everyValueHasTexts() {
        for (CodeStyleProperty<?> property : StandardCodeStyle.GROUP.getProperties()) {
            assertTexts(property);
        }
    }

    /**
     * The names in the keys of {@code .editorconfig} are the ones of IntelliJ IDEA, a shared project has to work in both.
     */
    @Test
    public void externalNames() {
        assertThat(StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE.getExternalName()).isEqualTo("space_before_class_left_brace");
        assertThat(StandardCodeStyle.SPACE_AROUND_ASSIGNMENT_OPERATORS.getExternalName()).isEqualTo("spaces_around_assignment_operators");
        assertThat(StandardCodeStyle.SPACE_WITHIN_EMPTY_METHOD_PARENTHESES.getExternalName())
            .isEqualTo("space_within_empty_method_parentheses");
        assertThat(StandardCodeStyle.BRACE_STYLE.getExternalName()).isEqualTo("block_brace_style");
        assertThat(StandardCodeStyle.DOWHILE_BRACE_FORCE.getExternalName()).isEqualTo("do_while_brace_force");
        assertThat(StandardCodeStyle.TAB_SIZE.getExternalName()).isEqualTo("tab_width");
        assertThat(StandardCodeStyle.GROUP.getProperties()).extracting(CodeStyleProperty::getExternalName).doesNotHaveDuplicates();
    }

    private static <T> void assertTexts(CodeStyleProperty<T> property) {
        assertThat(property.fromText(property.toText(property.getDefaultValue()))).as(property.getName()).isEqualTo(property.getDefaultValue());
        for (CodeStyleChoice<T> choice : property.getChoices()) {
            assertThat(property.fromText(choice.text())).as(property.getName()).isEqualTo(choice.value());
            assertThat(property.fromText(String.valueOf(toOldValue(choice.value())))).as(property.getName()).isEqualTo(choice.value());
        }
    }

    private static <T> Object setOtherValue(CodeStyleValues values, CodeStyleProperty<T> property) {
        T current = values.get(property);
        T other = switch (property.getKind()) {
            case BOOLEAN -> property.fromText(String.valueOf(!(Boolean) current));
            case INTEGER -> property.fromText(String.valueOf((Integer) current + 1));
            case CHOICE -> property.getChoices().stream().map(CodeStyleChoice::value).filter(it -> !it.equals(current)).findFirst().orElseThrow();
            default -> throw new IllegalArgumentException(property.toString());
        };
        assertThat(other).as(property.getName()).isNotNull();
        values.set(property, other);
        return property == StandardCodeStyle.WRAP_ON_TYPING ? ((Boolean) other ? 1 : 0) : other;
    }

    private static Object toOldValue(Object value) {
        if (value instanceof WrapType wrapType) {
            return wrapType == WrapType.CHOP_DOWN_IF_LONG ? 5 : wrapType.getLegacyRepresentation();
        }
        if (value instanceof BraceStyle braceStyle) {
            return braceStyle.intValue();
        }
        return value instanceof ForceBraces forceBraces ? forceBraces.intValue() : value;
    }

    private static List<Field> getOptions(Class<?> settingsClass) {
        List<Field> result = new ArrayList<>();
        for (Field field : settingsClass.getFields()) {
            if (!Modifier.isStatic(field.getModifiers())
                && field.getAnnotation(Deprecated.class) == null
                && !NOT_DESCRIBED.contains(field.getName())) {
                result.add(field);
            }
        }
        return result;
    }
}
