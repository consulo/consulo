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

import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.localize.LocalizeValue;
import consulo.util.lang.StringUtil;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * An option of the code style: its name, title, values and default. It holds no value, {@link CodeStyleValues} do.
 * <pre>
 * public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("JsonCodeStyleSettings");
 *
 * public static final CodeStyleProperty&lt;Boolean&gt; SPACE_AFTER_COLON = GROUP.bool("SPACE_AFTER_COLON")
 *     .title(JsonLocalize.spaceAfterColon())
 *     .defaultValue(true)
 *     .build();
 * </pre>
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public final class CodeStyleProperty<T> {
    public enum Kind {
        BOOLEAN,
        INTEGER,
        CHOICE,
        STRING,
        LIST,
        VALUE
    }

    public static final class Builder<T> {
        private final CodeStylePropertyGroup myGroup;
        private final String myName;
        private final Kind myKind;
        private final Function<String, @Nullable T> myReader;
        private final Function<T, String> myWriter;

        private LocalizeValue myTitle = LocalizeValue.empty();
        private LocalizeValue mySection = LocalizeValue.empty();
        private T myDefaultValue;
        private List<CodeStyleChoice<T>> myChoices = List.of();
        private int myMin = Integer.MIN_VALUE;
        private int myMax = Integer.MAX_VALUE;
        private String myExternalName;
        private @Nullable String myOldName;
        private boolean myOldGeneral;
        private final Map<String, T> myOldTexts = new HashMap<>();
        private @Nullable Function<Element, @Nullable T> myOldXmlReader;
        private @Nullable CodeStyleProperty<T> myInherited;
        private @Nullable Predicate<CodeStyleValues> myCondition;
        private @Nullable T myValueWhenDisabled;
        private LocalizeValue myDisabledReason = LocalizeValue.empty();
        private Predicate<T> myInputCondition = value -> true;
        private LocalizeValue myInvalidText = LocalizeValue.empty();

        Builder(
            CodeStylePropertyGroup group,
            String name,
            Kind kind,
            T defaultValue,
            Function<String, @Nullable T> reader,
            Function<T, String> writer
        ) {
            myGroup = group;
            myName = name;
            myKind = kind;
            myDefaultValue = defaultValue;
            myReader = reader;
            myWriter = writer;
            myExternalName = defaultExternalName(name);
        }

        Builder<T> choices(List<CodeStyleChoice<T>> choices) {
            myChoices = choices;
            return this;
        }

        Builder<T> range(int min, int max) {
            myMin = min;
            myMax = max;
            return this;
        }

        public Builder<T> title(LocalizeValue title) {
            myTitle = title;
            return this;
        }

        /**
         * The section of a page the property is usually in. The property whose title is the one of its section leads it: the
         * others belong to it.
         *
         * @see CodeStylePage#add
         */
        public Builder<T> section(LocalizeValue section) {
            mySection = section;
            return this;
        }

        /**
         * {@code false}, the lowest number or the first choice when it is not given.
         */
        public Builder<T> defaultValue(T value) {
            myDefaultValue = value;
            return this;
        }

        /**
         * The name in {@code .editorconfig}, without the prefix of the language. Made of the name when it is not given.
         */
        public Builder<T> externalName(String externalName) {
            myExternalName = externalName;
            return this;
        }

        /**
         * The name the option had in the XML of older versions, if it was another one.
         */
        public Builder<T> oldName(String oldName) {
            myOldName = oldName;
            return this;
        }

        /**
         * Older versions had the option among the general ones and not among the ones of the language.
         */
        public Builder<T> oldGeneral() {
            myOldGeneral = true;
            return this;
        }

        /**
         * What an option of another type stands for in the XML of older versions.
         */
        public Builder<T> oldText(String text, T value) {
            myOldTexts.put(text, value);
            return this;
        }

        /**
         * How to read an option which had elements of its own in the XML of older versions.
         *
         * @param reader gets the element with the name of the option
         */
        public Builder<T> oldXml(Function<Element, @Nullable T> reader) {
            myOldXmlReader = reader;
            return this;
        }

        /**
         * As long as nothing is set the value is the one of the other property.
         */
        public Builder<T> inherits(CodeStyleProperty<T> property) {
            myInherited = property;
            return this;
        }

        /**
         * The property has an effect only under the condition. What is set is kept, but the formatter gets the other value.
         *
         * @param reason tells the user why the property is disabled
         */
        public Builder<T> enabledWhen(Predicate<CodeStyleValues> condition, T valueWhenDisabled, LocalizeValue reason) {
            myCondition = condition;
            myValueWhenDisabled = valueWhenDisabled;
            myDisabledReason = reason;
            return this;
        }

        /**
         * What the user can type in a field. Values which are stored already are taken as they are.
         *
         * @param condition not asked when the text is no value of the property at all
         * @param error     told the user when the text is refused
         */
        public Builder<T> input(Predicate<T> condition, LocalizeValue error) {
            myInputCondition = condition;
            myInvalidText = error;
            return this;
        }

        public CodeStyleProperty<T> build() {
            CodeStyleProperty<T> property = new CodeStyleProperty<>(this);
            myGroup.register(property);
            return property;
        }

        private static String defaultExternalName(String name) {
            String lowerCased = name.toLowerCase(Locale.ROOT);
            if (lowerCased.startsWith("space_within_") || lowerCased.startsWith("space_around_")) {
                return "spaces_" + lowerCased.substring("space_".length());
            }
            return lowerCased;
        }
    }

    private final CodeStylePropertyGroup myGroup;
    private final String myName;
    private final Kind myKind;
    private final LocalizeValue myTitle;
    private final LocalizeValue mySection;
    private final T myDefaultValue;
    private final List<CodeStyleChoice<T>> myChoices;
    private final int myMin;
    private final int myMax;
    private final String myExternalName;
    private final @Nullable String myOldName;
    private final boolean myOldGeneral;
    private final Map<String, T> myOldTexts;
    private final @Nullable Function<Element, @Nullable T> myOldXmlReader;
    private final @Nullable CodeStyleProperty<T> myInherited;
    private final @Nullable Predicate<CodeStyleValues> myCondition;
    private final @Nullable T myValueWhenDisabled;
    private final LocalizeValue myDisabledReason;
    private final Predicate<T> myInputCondition;
    private final LocalizeValue myInvalidText;
    private final Function<String, @Nullable T> myReader;
    private final Function<T, String> myWriter;

    private CodeStyleProperty(Builder<T> builder) {
        myGroup = builder.myGroup;
        myName = builder.myName;
        myKind = builder.myKind;
        myTitle = builder.myTitle;
        mySection = builder.mySection;
        myDefaultValue = builder.myDefaultValue;
        myChoices = builder.myChoices;
        myMin = builder.myMin;
        myMax = builder.myMax;
        myExternalName = builder.myExternalName;
        myOldName = builder.myOldName;
        myOldGeneral = builder.myOldGeneral;
        myOldTexts = Map.copyOf(builder.myOldTexts);
        myOldXmlReader = builder.myOldXmlReader;
        myInherited = builder.myInherited;
        myCondition = builder.myCondition;
        myValueWhenDisabled = builder.myValueWhenDisabled;
        myDisabledReason = builder.myDisabledReason;
        myInputCondition = builder.myInputCondition;
        myInvalidText = builder.myInvalidText;
        myReader = builder.myReader;
        myWriter = builder.myWriter;
    }

    public CodeStylePropertyGroup getGroup() {
        return myGroup;
    }

    public String getName() {
        return myName;
    }

    public Kind getKind() {
        return myKind;
    }

    public LocalizeValue getTitle() {
        return myTitle;
    }

    public LocalizeValue getSection() {
        return mySection;
    }

    /**
     * The default of the property itself, a language may have another one: {@link CodeStyleValues#getDefault}.
     */
    public T getDefaultValue() {
        return myDefaultValue;
    }

    /**
     * @return the values the user can choose from, empty if the property is not a choice
     */
    public List<CodeStyleChoice<T>> getChoices() {
        return myChoices;
    }

    public int getMin() {
        return myMin;
    }

    public int getMax() {
        return myMax;
    }

    public String getExternalName() {
        return myExternalName;
    }

    public @Nullable String getOldName() {
        return myOldName;
    }

    public boolean isOldGeneral() {
        return myOldGeneral;
    }

    public @Nullable CodeStyleProperty<T> getInherited() {
        return myInherited;
    }

    public LocalizeValue getDisabledReason() {
        return myDisabledReason;
    }

    /**
     * @return what the user is told when {@link #parseInput} refuses a text
     */
    public LocalizeValue getInvalidText() {
        return myInvalidText.orIfEmpty(CodeStyleLocalize.codeStyleValueInvalid(myTitle.map(text -> StringUtil.trimEnd(text, ":"))));
    }

    /**
     * @param text typed by the user
     * @return {@code null} if the property can't have this value
     */
    public @Nullable T parseInput(String text) {
        T value = fromText(text);
        return value == null || !myInputCondition.test(value) ? null : value;
    }

    /**
     * @return what the formatter gets when the property is disabled, {@code null} if it is enabled
     */
    @Nullable T getValueIfDisabled(CodeStyleValues values) {
        return myCondition == null || myCondition.test(values) ? null : myValueWhenDisabled;
    }

    /**
     * The text of a value as it is saved.
     */
    public String toText(T value) {
        return myWriter.apply(value);
    }

    /**
     * @param text a text of {@link #toText} or one of an older version
     * @return {@code null} if the text does not fit the property
     */
    public @Nullable T fromText(String text) {
        T value = myOldTexts.get(text);
        if (value != null) {
            return value;
        }
        if (myOldXmlReader != null && text.startsWith("<")) {
            Element element = CodeStyleXml.parse(text);
            return element == null ? null : myOldXmlReader.apply(element);
        }
        return myReader.apply(text);
    }

    /**
     * Sets the value given as a text.
     *
     * @return {@code false} if the text does not fit the property, nothing is changed then
     */
    public boolean setFromText(CodeStyleValues values, String text) {
        T value = fromText(text);
        if (value == null) {
            return false;
        }
        values.set(this, value);
        return true;
    }

    @Override
    public String toString() {
        return myGroup + "." + myName;
    }
}
