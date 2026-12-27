// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.codeStyle;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.component.extension.ExtensionException;
import consulo.component.persist.UnknownElementCollector;
import consulo.component.persist.UnknownElementWriter;
import consulo.component.util.SimpleModificationTracker;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.codeStyle.arrangement.ArrangementSettings;
import consulo.language.codeStyle.arrangement.ArrangementUtil;
import consulo.language.codeStyle.arrangement.Rearranger;
import consulo.language.codeStyle.internal.property.CodeStyleBridge;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.LanguageCodeStyleProvider;
import consulo.language.codeStyle.setting.CodeStyleSettingsProvider;
import consulo.language.codeStyle.setting.FileTypeIndentOptionsProvider;
import consulo.language.codeStyle.setting.LanguageCodeStyleSettingsProvider;
import consulo.language.file.LanguageFileType;
import consulo.language.plain.PlainTextFileType;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiFile;
import consulo.language.util.LanguageUtil;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.project.Project;
import consulo.ui.image.Image;
import consulo.util.collection.ClassMap;
import consulo.util.collection.JBIterable;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import consulo.util.lang.reflect.ReflectionUtil;
import consulo.util.xml.serializer.*;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import consulo.virtualFileSystem.fileType.UnknownFileType;
import org.jdom.Element;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * <p>
 * A container for global, language and custom code style settings and indent options. Global options are default options for multiple
 * languages and language-independent settings. Global (default) options which may be overwritten by a specific language can be retrieved
 * using {@code getDefault...()} methods. Use {@link #getCommonSettings(Language)} to retrieve code style options for a language. Some
 * languages may have specific options which are stored in a class derived from {@link CustomCodeStyleSettings}.
 * Use {@link #getCustomSettings(Class)} to access them. For indent options use one of {@code getIndentOptions(...)} methods. In most cases
 * you need {@link #getIndentOptionsByFile(PsiFile)}.
 * </p>
 * <p>
 * Consider also using an utility {@link consulo.ide.impl.idea.application.options.CodeStyle} class which encapsulates the above methods where possible.
 * </p>
 * <p>
 * <b>Note:</b> A direct use of any non-final public fields from {@code CodeStyleSettings} class is strongly discouraged. These fields,
 * as well as the inheritance from {@code CommonCodeStyleSettings}, are left only for backwards compatibility and may be removed in the future.
 */
@SuppressWarnings("deprecation")
public class CodeStyleSettings extends LegacyCodeStyleSettings implements Cloneable, ImportsLayoutSettings, CodeStyleConstraints {
    public static final int CURR_VERSION = 173;

    private static final Logger LOG = Logger.getInstance(CodeStyleSettings.class);
    public static final String VERSION_ATTR = "version";

    private final ClassMap<CustomCodeStyleSettings> myCustomSettings = new ClassMap<>();

    private static final String REPEAT_ANNOTATIONS = "REPEAT_ANNOTATIONS";
    private static final String ADDITIONAL_INDENT_OPTIONS = "ADDITIONAL_INDENT_OPTIONS";

    private static final String FILETYPE = "fileType";
    private CommonCodeStyleSettingsManager myCommonSettingsManager = new CommonCodeStyleSettingsManager(this);

    private static CodeStyleSettings myDefaults;

    private UnknownElementWriter myUnknownElementWriter = UnknownElementWriter.EMPTY;

    private final Object myValuesLock = new Object();
    // the languages described by LanguageCodeStyleProvider
    private final Map<Language, CodeStyleValues> myValues = new ConcurrentHashMap<>();

    // only in the settings of a single file
    private @Nullable CodeStyleFileLayer myFileLayer;

    private final SoftMargins mySoftMargins = new SoftMargins();

    private final ExcludedFiles myExcludedFiles = new ExcludedFiles();

    private int myVersion = CURR_VERSION;

    private final SimpleModificationTracker myModificationTracker = new SimpleModificationTracker();

    public CodeStyleSettings() {
        this(true, true);
    }

    public CodeStyleSettings(boolean loadExtensions, boolean needRegistration) {
        initTypeToName();
        initImportsByDefault();

        if (loadExtensions) {
            Application application = Application.get();

            application.getExtensionPoint(CodeStyleSettingsProvider.class)
                .forEach(provider -> addCustomSettings(provider.createCustomSettings(this)));

            application.getExtensionPoint(LanguageCodeStyleSettingsProvider.class)
                .forEach(provider -> addCustomSettings(provider.createCustomSettings(this)));
        }
    }

    private void initImportsByDefault() {
        PACKAGES_TO_USE_IMPORT_ON_DEMAND.addEntry(new PackageEntry(false, "java.awt", false));
        PACKAGES_TO_USE_IMPORT_ON_DEMAND.addEntry(new PackageEntry(false, "javax.swing", false));
        IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.ALL_OTHER_IMPORTS_ENTRY);
        IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.BLANK_LINE_ENTRY);
        IMPORT_LAYOUT_TABLE.addEntry(new PackageEntry(false, "javax", true));
        IMPORT_LAYOUT_TABLE.addEntry(new PackageEntry(false, "java", true));
        IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.BLANK_LINE_ENTRY);
        IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY);
    }

    private void initTypeToName() {
        initGeneralLocalVariable(PARAMETER_TYPE_TO_NAME);
        initGeneralLocalVariable(LOCAL_VARIABLE_TYPE_TO_NAME);
        PARAMETER_TYPE_TO_NAME.addPair("*Exception", "e");
    }

    private static void initGeneralLocalVariable(TypeToNameMap map) {
        map.addPair("int", "i");
        map.addPair("byte", "b");
        map.addPair("char", "c");
        map.addPair("long", "l");
        map.addPair("short", "i");
        map.addPair("boolean", "b");
        map.addPair("double", "v");
        map.addPair("float", "v");
        map.addPair("java.lang.Object", "o");
        map.addPair("java.lang.String", "s");
    }

    public void setParentSettings(CodeStyleSettings parent) {
        myParentSettings = parent;
    }

    public CodeStyleSettings getParentSettings() {
        return myParentSettings;
    }

    private void addCustomSettings(CustomCodeStyleSettings settings) {
        if (settings != null) {
            synchronized (myCustomSettings) {
                myCustomSettings.put(settings.getClass(), settings);
            }
        }
    }

    public <T extends CustomCodeStyleSettings> T getCustomSettings(Class<T> aClass) {
        synchronized (myCustomSettings) {
            //noinspection unchecked
            T result = (T)myCustomSettings.get(aClass);
            if (result == null) {
                result = createMissingCustomSettings(aClass);
            }
            if (result == null) {
                throw new RuntimeException(
                    "Unable to get registered settings of #" + aClass.getSimpleName() + " (" + aClass.getName() + ")"
                );
            }
            return result;
        }
    }

    /**
     * Settings of a provider added after this instance was created - from a plugin loaded at runtime.
     */
    @SuppressWarnings("unchecked")
    private <T extends CustomCodeStyleSettings> @Nullable T createMissingCustomSettings(Class<T> aClass) {
        Application application = Application.get();
        CustomCodeStyleSettings created = application.getExtensionPoint(CodeStyleSettingsProvider.class)
            .computeSafeIfAny(provider -> matchCustomSettings(provider.createCustomSettings(this), aClass));
        if (created == null) {
            created = application.getExtensionPoint(LanguageCodeStyleSettingsProvider.class)
                .computeSafeIfAny(provider -> matchCustomSettings(provider.createCustomSettings(this), aClass));
        }
        if (created != null) {
            restoreCustomSettings(created);
            myCustomSettings.put(aClass, created);
        }
        return (T) created;
    }

    private void restoreCustomSettings(CustomCodeStyleSettings settings) {
        Element element = new Element("temp");
        for (String tagName : settings.getKnownTagNames()) {
            Element unknown = myUnknownElementWriter.get(tagName);
            if (unknown != null) {
                element.addContent(unknown.clone());
            }
        }
        if (element.getChildren().isEmpty()) {
            return;
        }

        try {
            settings.readExternal(element);
            myUnknownElementWriter = myUnknownElementWriter.without(settings.getKnownTagNames());
        }
        catch (InvalidDataException e) {
            LOG.error(e);
        }
    }

    /**
     * @return the code style of the language, or of the nearest language it is based on which has one
     */
    public CodeStyleValues getValues(Language language) {
        CodeStyleDescription description = CodeStyleDescription.forLanguage(language);
        return description == null ? new CodeStyleValues(this, new CodeStyleDescription(language)) : getValues(description);
    }

    private CodeStyleValues getValues(CodeStyleDescription description) {
        CodeStyleValues values = myValues.get(description.getLanguage());
        if (values != null) {
            return values;
        }

        synchronized (myValuesLock) {
            values = myValues.get(description.getLanguage());
            if (values == null) {
                values = new CodeStyleValues(this, description);
                myValues.put(description.getLanguage(), values);
                CodeStyleSchemeState state = takeUnknownState(description);
                values.readState(state);
                readArrangement(description.getLanguage(), state);
            }
            return values;
        }
    }

    /**
     * The old settings do not know a described language and its groups, so they keep them as unknown ones.
     */
    private CodeStyleSchemeState takeUnknownState(CodeStyleDescription description) {
        Element element = new Element("temp");
        Element languageElement = myCommonSettingsManager.takeUnknownSettings(description.getLanguage().getID());
        if (languageElement != null) {
            element.addContent(languageElement.clone());
        }

        CodeStyleSchemeState state = CodeStyleXml.readScheme(element);
        List<String> groupIds = new ArrayList<>();
        for (CodeStylePropertyGroup group : description.getGroups()) {
            groupIds.add(group.getId());
            Element groupElement = myUnknownElementWriter.get(group.getId());
            if (groupElement != null) {
                state.setGroup(group.getId(), CodeStyleXml.readGroup(groupElement));
            }
        }
        myUnknownElementWriter = myUnknownElementWriter.without(groupIds);
        return state;
    }

    /**
     * The rules of the arrangement have no property, they stay in the old settings.
     */
    private void readArrangement(Language language, CodeStyleSchemeState state) {
        String text = state.arrangements == null ? null : state.arrangements.get(language.getID());
        CommonCodeStyleSettings settings = findOwnCommonSettings(language);
        Element element = text == null ? null : CodeStyleXml.parse(text);
        if (element == null || settings == null || Rearranger.forLanguage(language) == null) {
            return;
        }

        ArrangementSettings arrangement = ArrangementUtil.readExternal(element, language);
        if (arrangement != null) {
            settings.setArrangementSettings(arrangement);
        }
    }

    private void writeArrangement(Language language, CodeStyleSchemeState state) {
        CommonCodeStyleSettings settings = findOwnCommonSettings(language);
        ArrangementSettings arrangement = settings == null ? null : settings.getArrangementSettings();
        if (arrangement == null) {
            return;
        }

        Element element = new Element("arrangement");
        ArrangementUtil.writeExternal(element, arrangement, language);
        if (!element.getChildren().isEmpty()) {
            state.setArrangement(language.getID(), JDOMUtil.writeElement(element));
        }
    }

    /**
     * @return the value of an option which does not belong to a language
     */
    public <T> T getGeneral(CodeStyleProperty<T> property) {
        return CodeStyleBridge.getGeneral(this, property);
    }

    private @Nullable CommonCodeStyleSettings findCommonSettings(@Nullable Language language) {
        if (language != null) {
            CodeStyleDescription description = CodeStyleDescription.forLanguage(language);
            if (description != null) {
                // fills the settings of the language when it is called first
                getValues(description);
            }
        }
        return myCommonSettingsManager.getCommonSettings(language);
    }

    /**
     * Only for {@link CodeStyleBridge}.
     */
    public @Nullable CommonCodeStyleSettings findOwnCommonSettings(Language language) {
        return myCommonSettingsManager.getOwnCommonSettings(language);
    }

    /**
     * @return what is set, as it is saved
     */
    public CodeStyleSchemeState getState() {
        Collection<CodeStyleDescription> descriptions = CodeStyleDescription.getAll();
        for (CodeStyleDescription description : descriptions) {
            getValues(description);
        }

        Element element = new Element("temp");
        try {
            writeExternal(element);
        }
        catch (WriteExternalException e) {
            LOG.error(e);
        }

        CodeStyleSchemeState state = CodeStyleXml.readScheme(element);
        for (CodeStyleDescription description : descriptions) {
            getValues(description).writeState(state);
            writeArrangement(description.getLanguage(), state);
        }
        return state;
    }

    public void loadState(CodeStyleSchemeState state) {
        synchronized (myValuesLock) {
            myValues.clear();
            try {
                readExternal(CodeStyleXml.writeScheme(state));
            }
            catch (InvalidDataException e) {
                LOG.error(e);
            }
        }
    }

    /**
     * Adds settings of a plugin loaded at runtime.
     */
    public void addPluginSettings() {
        myCommonSettingsManager.addPluginLanguageSettings();
    }

    /**
     * Settings of a plugin unloaded at runtime are kept as unknown elements, so they are saved and come back with the plugin.
     */
    public void removePluginSettings(ClassLoader classLoader) {
        removePluginValues(classLoader);

        myCommonSettingsManager.removePluginLanguageSettings(classLoader);

        synchronized (myCustomSettings) {
            CodeStyleSettings parentSettings = null;
            for (CustomCodeStyleSettings settings : new ArrayList<>(myCustomSettings.values())) {
                if (settings.getClass().getClassLoader() != classLoader) {
                    continue;
                }

                if (parentSettings == null) {
                    parentSettings = new CodeStyleSettings();
                }

                Element element = new Element("temp");
                try {
                    settings.writeExternal(element, parentSettings.getCustomSettings(settings.getClass()));
                }
                catch (WriteExternalException e) {
                    LOG.error(e);
                }
                List<Element> children = new ArrayList<>();
                for (Element child : element.getChildren()) {
                    children.add(child.clone());
                }
                myUnknownElementWriter = myUnknownElementWriter.with(children);
                myCustomSettings.remove(settings.getClass());
            }
        }

        synchronized (myAdditionalIndentOptions) {
            for (FileType fileType : new ArrayList<>(myAdditionalIndentOptions.keySet())) {
                if (fileType.getClass().getClassLoader() != classLoader) {
                    continue;
                }

                CommonCodeStyleSettings.IndentOptions options = new CommonCodeStyleSettings.IndentOptions();
                options.copyFrom(myAdditionalIndentOptions.remove(fileType));
                myAdditionalIndentOptions.put(new TempFileType(fileType.getDefaultExtension()), options);
            }
        }
    }

    private void removePluginValues(ClassLoader classLoader) {
        synchronized (myValuesLock) {
            for (CodeStyleValues values : new ArrayList<>(myValues.values())) {
                Language language = values.getLanguage();
                if (language.getClass().getClassLoader() != classLoader) {
                    continue;
                }

                CodeStyleSchemeState state = new CodeStyleSchemeState();
                values.writeState(state);
                List<Element> groups = new ArrayList<>();
                for (Element child : CodeStyleXml.writeScheme(state).getChildren()) {
                    if (CommonCodeStyleSettingsManager.COMMON_SETTINGS_TAG.equals(child.getName())) {
                        myCommonSettingsManager.putUnknownSettings(language.getID(), child.clone());
                    }
                    else {
                        groups.add(child.clone());
                    }
                }
                myUnknownElementWriter = myUnknownElementWriter.with(groups);
                myValues.remove(language);
            }
        }
    }

    private static @Nullable CustomCodeStyleSettings matchCustomSettings(@Nullable CustomCodeStyleSettings settings, Class<?> aClass) {
        return settings != null && settings.getClass() == aClass ? settings : null;
    }

    @Override
    public CodeStyleSettings clone() {
        CodeStyleSettings clone = new CodeStyleSettings();
        clone.myFileLayer = myFileLayer;
        clone.copyFrom(this);
        return clone;
    }

    /**
     * @return a copy of the settings with the changes for a file
     */
    public CodeStyleSettings withFileLayer(CodeStyleFileLayer layer) {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.myFileLayer = layer;
        settings.copyFrom(this);
        if (!settings.myLoadedAdditionalIndentOptions) {
            settings.loadAdditionalIndentOptions();
        }
        CodeStyleBridge.apply(layer, settings.OTHER_INDENT_OPTIONS);
        for (CommonCodeStyleSettings.IndentOptions options : settings.myAdditionalIndentOptions.values()) {
            CodeStyleBridge.apply(layer, options);
        }
        CodeStyleBridge.applyGeneral(layer, settings);
        for (CommonCodeStyleSettings languageSettings : settings.myCommonSettingsManager.getAllSettings()) {
            // the values of a described language know the layer themselves
            if (!settings.myValues.containsKey(languageSettings.getLanguage())) {
                CodeStyleBridge.apply(layer, languageSettings);
            }
        }
        layer.applyChanges(settings);
        return settings;
    }

    /**
     * @return what is changed for the file these settings were made for, {@code null} if these are not the settings of a single file
     */
    public @Nullable CodeStyleFileLayer getFileLayer() {
        return myFileLayer;
    }

    private void copyCustomSettingsFrom(CodeStyleSettings from) {
        synchronized (myCustomSettings) {
            myCustomSettings.clear();

            for (CustomCodeStyleSettings settings : from.getCustomSettingsValues()) {
                addCustomSettings((CustomCodeStyleSettings)settings.clone());
            }

            FIELD_TYPE_TO_NAME.copyFrom(from.FIELD_TYPE_TO_NAME);
            STATIC_FIELD_TYPE_TO_NAME.copyFrom(from.STATIC_FIELD_TYPE_TO_NAME);
            PARAMETER_TYPE_TO_NAME.copyFrom(from.PARAMETER_TYPE_TO_NAME);
            LOCAL_VARIABLE_TYPE_TO_NAME.copyFrom(from.LOCAL_VARIABLE_TYPE_TO_NAME);

            PACKAGES_TO_USE_IMPORT_ON_DEMAND.copyFrom(from.PACKAGES_TO_USE_IMPORT_ON_DEMAND);
            IMPORT_LAYOUT_TABLE.copyFrom(from.IMPORT_LAYOUT_TABLE);

            OTHER_INDENT_OPTIONS.copyFrom(from.OTHER_INDENT_OPTIONS);

            myAdditionalIndentOptions.clear();
            for (Map.Entry<FileType, CommonCodeStyleSettings.IndentOptions> optionEntry : from.myAdditionalIndentOptions.entrySet()) {
                CommonCodeStyleSettings.IndentOptions options = optionEntry.getValue();
                myAdditionalIndentOptions.put(optionEntry.getKey(), (CommonCodeStyleSettings.IndentOptions)options.clone());
            }

            myCommonSettingsManager = from.myCommonSettingsManager.clone(this);

            myRepeatAnnotations.clear();
            myRepeatAnnotations.addAll(from.myRepeatAnnotations);
        }
    }

    public void copyFrom(CodeStyleSettings from) {
        CommonCodeStyleSettings.copyPublicFields(from, this);
        CommonCodeStyleSettings.copyPublicFields(from.OTHER_INDENT_OPTIONS, OTHER_INDENT_OPTIONS);
        mySoftMargins.setValues(from.getDefaultSoftMargins());
        myExcludedFiles.setDescriptors(from.getExcludedFiles().getDescriptors());
        copyCustomSettingsFrom(from);
        myUnknownElementWriter = from.myUnknownElementWriter;

        synchronized (myValuesLock) {
            myValues.clear();
            for (CodeStyleValues values : from.myValues.values()) {
                CodeStyleValues copy = values.copy(this);
                myValues.put(values.getLanguage(), copy);
                // a copy for the same file has everything already, also what was changed without a property
                if (myFileLayer == null || myFileLayer != from.myFileLayer) {
                    CodeStyleBridge.apply(copy);
                }
            }
        }
    }

    public boolean USE_SAME_INDENTS;

    public boolean IGNORE_SAME_INDENTS_FOR_LANGUAGES;

    public boolean AUTODETECT_INDENTS = true;

    public final CommonCodeStyleSettings.IndentOptions OTHER_INDENT_OPTIONS = new CommonCodeStyleSettings.IndentOptions();

    private final Map<FileType, CommonCodeStyleSettings.IndentOptions> myAdditionalIndentOptions = new LinkedHashMap<>();

    private static final String ourSystemLineSeparator = Platform.current().os().lineSeparator().getSeparatorString();

    /**
     * Line separator. It can be null if chosen line separator is "System-dependent"!
     */
    public String LINE_SEPARATOR;

    /**
     * @return line separator. If chosen line separator is "System-dependent" method returns default separator for this OS.
     */
    public String getLineSeparator() {
        return LINE_SEPARATOR != null ? LINE_SEPARATOR : ourSystemLineSeparator;
    }

    // region Java settings (legacy)
    //----------------- NAMING CONVENTIONS --------------------

    /**
     * @deprecated Use JavaCodeStyleSettings.FIELD_NAME_PREFIX
     */
    @Deprecated
    public String FIELD_NAME_PREFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.STATIC_FIELD_NAME_PREFIX
     */
    @Deprecated
    public String STATIC_FIELD_NAME_PREFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.PARAMETER_NAME_PREFIX
     */
    @Deprecated
    public String PARAMETER_NAME_PREFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.LOCAL_VARIABLE_NAME_PREFIX
     */
    @Deprecated
    public String LOCAL_VARIABLE_NAME_PREFIX = "";

    /**
     * @deprecated Use JavaCodeStyleSettings.FIELD_NAME_SUFFIX
     */
    @Deprecated
    public String FIELD_NAME_SUFFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.STATIC_FIELD_NAME_SUFFIX
     */
    @Deprecated
    public String STATIC_FIELD_NAME_SUFFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.PARAMETER_NAME_SUFFIX
     */
    @Deprecated
    public String PARAMETER_NAME_SUFFIX = "";
    /**
     * @deprecated Use JavaCodeStyleSettings.LOCAL_VARIABLE_NAME_SUFFIX
     */
    @Deprecated
    public String LOCAL_VARIABLE_NAME_SUFFIX = "";

    /**
     * @deprecated Use JavaCodeStyleSettings.PREFER_LONGER_NAMES
     */
    @Deprecated
    public boolean PREFER_LONGER_NAMES = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.FILED_TYPE_TO_NAME
     */
    @Deprecated
    public final TypeToNameMap FIELD_TYPE_TO_NAME = new TypeToNameMap();
    /**
     * @deprecated Use JavaCodeStyleSettings.STATIC_FIELD_TYPE_TO_NAME
     */
    @Deprecated
    public final TypeToNameMap STATIC_FIELD_TYPE_TO_NAME = new TypeToNameMap();
    /**
     * @deprecated Use JavaCodeStyleSettings.PARAMETER_TYPE_TO_NAME
     */
    @Deprecated
    public final TypeToNameMap PARAMETER_TYPE_TO_NAME = new TypeToNameMap();
    /**
     * @deprecated Use JavaCodeStyleSettings.LOCAL_VARIABLE_TYPE_TO_NAME
     */
    @Deprecated
    public final TypeToNameMap LOCAL_VARIABLE_TYPE_TO_NAME = new TypeToNameMap();

    //----------------- 'final' modifier settings -------
    /**
     * @deprecated Use JavaCodeStyleSettings.GENERATE_FINAL_LOCALS
     */
    @Deprecated
    public boolean GENERATE_FINAL_LOCALS;
    /**
     * @deprecated Use JavaCodeStyleSettings.GENERATE_FINAL_PARAMETERS
     */
    @Deprecated
    public boolean GENERATE_FINAL_PARAMETERS;

    //----------------- visibility -----------------------------
    /**
     * @deprecated Use JavaCodeStyleSettings.VISIBILITY
     */
    @Deprecated
    public String VISIBILITY = "public";

    //----------------- generate parentheses around method arguments ----------
    /**
     * @deprecated Use RubyCodeStyleSettings.PARENTHESES_AROUND_METHOD_ARGUMENTS
     */
    @Deprecated
    public boolean PARENTHESES_AROUND_METHOD_ARGUMENTS = true;

    //----------------- annotations ----------------
    /**
     * @deprecated Use JavaCodeStyleSettings.USE_EXTERNAL_ANNOTATIONS
     */
    @Deprecated
    public boolean USE_EXTERNAL_ANNOTATIONS;
    /**
     * @deprecated Use JavaCodeStyleSettings.INSERT_OVERRIDE_ANNOTATIONS
     */
    @Deprecated
    public boolean INSERT_OVERRIDE_ANNOTATION = true;

    //----------------- override -------------------
    /**
     * @deprecated Use JavaCodeStyleSettings.REPEAT_SYNCHRONIZED
     */
    @Deprecated
    public boolean REPEAT_SYNCHRONIZED = true;

    private final List<String> myRepeatAnnotations = new ArrayList<>();

    /**
     * @deprecated Use JavaCodeStyleSettings.getRepeatAnnotations()
     */
    @Deprecated
    public List<String> getRepeatAnnotations() {
        return myRepeatAnnotations;
    }

    /**
     * @deprecated Use JavaCodeStyleSettings.setRepeatAnnotations()
     */
    @Deprecated
    public void setRepeatAnnotations(List<String> repeatAnnotations) {
        myRepeatAnnotations.clear();
        myRepeatAnnotations.addAll(repeatAnnotations);
    }

    //----------------- FUNCTIONAL EXPRESSIONS -----

    /**
     * @deprecated Use JavaCodeStyleSettings.REPLACE_INSTANCE_OF
     */
    @Deprecated
    public boolean REPLACE_INSTANCEOF = false;
    /**
     * @deprecated Use JavaCodeStyleSettings.REPLACE_CAST
     */
    @Deprecated
    public boolean REPLACE_CAST = false;
    /**
     * @deprecated Use JavaCodeStyleSettings.REPLACE_NULL_CHECK
     */
    @Deprecated
    public boolean REPLACE_NULL_CHECK = true;

    //----------------- JAVA IMPORTS (deprecated, moved to JavaCodeStyleSettings) --------------------

    /**
     * @deprecated Use JavaCodeStyleSettings.LAYOUT_STATIC_IMPORTS_SEPARATELY
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public boolean LAYOUT_STATIC_IMPORTS_SEPARATELY = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.USE_FQ_CLASS_NAMES
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public boolean USE_FQ_CLASS_NAMES;

    /**
     * @deprecated use com.intellij.psi.codeStyle.JavaCodeStyleSettings.CLASS_NAMES_IN_JAVADOC
     */
    @Deprecated
    public boolean USE_FQ_CLASS_NAMES_IN_JAVADOC = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.USE_SINGLE_CLASS_IMPORTS
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public boolean USE_SINGLE_CLASS_IMPORTS = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.INSERT_INNER_CLASS_IMPORTS
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public boolean INSERT_INNER_CLASS_IMPORTS;

    /**
     * @deprecated Use JavaCodeStyleSettings.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public int CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND = 5;

    /**
     * @deprecated Use JavaCodeStyleSettings.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public int NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND = 3;

    /**
     * @deprecated Use JavaCodeStyleSettings.PACKAGES_TO_USE_IMPORT_ON_DEMAND
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public final PackageEntryTable PACKAGES_TO_USE_IMPORT_ON_DEMAND = new PackageEntryTable();

    /**
     * @deprecated Use JavaCodeStyleSettings.IMPORT_LAYOUT_TABLE
     */
    @SuppressWarnings("DeprecatedIsStillUsed")
    @Deprecated
    public final PackageEntryTable IMPORT_LAYOUT_TABLE = new PackageEntryTable();

    @Override
    @Deprecated
    public boolean isLayoutStaticImportsSeparately() {
        return LAYOUT_STATIC_IMPORTS_SEPARATELY;
    }

    @Override
    @Deprecated
    public void setLayoutStaticImportsSeparately(boolean value) {
        LAYOUT_STATIC_IMPORTS_SEPARATELY = value;
    }

    @Deprecated
    @Override
    public int getNamesCountToUseImportOnDemand() {
        return NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND;
    }

    @Deprecated
    @Override
    public void setNamesCountToUseImportOnDemand(int value) {
        NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND = value;
    }

    @Deprecated
    @Override
    public int getClassCountToUseImportOnDemand() {
        return CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND;
    }

    @Deprecated
    @Override
    public void setClassCountToUseImportOnDemand(int value) {
        CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND = value;
    }

    @Deprecated
    @Override
    public boolean isInsertInnerClassImports() {
        return INSERT_INNER_CLASS_IMPORTS;
    }

    @Deprecated
    @Override
    public void setInsertInnerClassImports(boolean value) {
        INSERT_INNER_CLASS_IMPORTS = value;
    }

    @Deprecated
    @Override
    public boolean isUseSingleClassImports() {
        return USE_SINGLE_CLASS_IMPORTS;
    }

    @Deprecated
    @Override
    public void setUseSingleClassImports(boolean value) {
        USE_SINGLE_CLASS_IMPORTS = value;
    }

    @Deprecated
    @Override
    public boolean isUseFqClassNames() {
        return USE_FQ_CLASS_NAMES;
    }

    @Deprecated
    @Override
    public void setUseFqClassNames(boolean value) {
        USE_FQ_CLASS_NAMES = value;
    }

    @Deprecated
    @Override
    public PackageEntryTable getImportLayoutTable() {
        return IMPORT_LAYOUT_TABLE;
    }

    @Deprecated
    @Override
    public PackageEntryTable getPackagesToUseImportOnDemand() {
        return PACKAGES_TO_USE_IMPORT_ON_DEMAND;
    }

    // endregion

// region ORDER OF MEMBERS

    @Deprecated
    public int STATIC_FIELDS_ORDER_WEIGHT = 1;
    @Deprecated
    public int FIELDS_ORDER_WEIGHT = 2;
    @Deprecated
    public int CONSTRUCTORS_ORDER_WEIGHT = 3;
    @Deprecated
    public int STATIC_METHODS_ORDER_WEIGHT = 4;
    @Deprecated
    public int METHODS_ORDER_WEIGHT = 5;
    @Deprecated
    public int STATIC_INNER_CLASSES_ORDER_WEIGHT = 6;
    @Deprecated
    public int INNER_CLASSES_ORDER_WEIGHT = 7;

// endregion

// region WRAPPING
    /**
     * @deprecated Use get/setRightMargin() methods instead.
     */
    @SuppressWarnings({"DeprecatedIsStillUsed", "MissingDeprecatedAnnotation"})
    public int RIGHT_MARGIN = 120;
    /**
     * <b>Do not use this field directly since it doesn't reflect a setting for a specific language which may
     * overwrite this one. Call {@link #isWrapOnTyping(Language)} method instead.</b>
     *
     * @see CommonCodeStyleSettings#WRAP_ON_TYPING
     */
    public boolean WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN;

// endregion

// region Javadoc formatting options

    /**
     * @deprecated Use JavaCodeStyleSettings.ENABLE_JAVADOC_FORMATTING
     */
    @Deprecated
    public boolean ENABLE_JAVADOC_FORMATTING = true;

    /**
     * Align parameter comments to longest parameter name.JD_ALIGN_PARAM_COMMENTS
     *
     * @deprecated Use JavaCodeStyleSettings.JD_ALIGN_PARAM_COMMENTS
     */
    @Deprecated
    public boolean JD_ALIGN_PARAM_COMMENTS = true;

    /**
     * Align exception comments to longest exception name
     *
     * @deprecated Use JavaCodeStyleSettings.JD_ALIGN_EXCEPTION_COMMENTS
     */
    @Deprecated
    public boolean JD_ALIGN_EXCEPTION_COMMENTS = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_ADD_BLANK_AFTER_PARM_COMMENTS;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_ADD_BLANK_AFTER_RETURN;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_ADD_BLANK_AFTER_DESCRIPTION = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_P_AT_EMPTY_LINES = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_KEEP_INVALID_TAGS = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_KEEP_EMPTY_LINES = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_DO_NOT_WRAP_ONE_LINE_COMMENTS;

    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_USE_THROWS_NOT_EXCEPTION = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_KEEP_EMPTY_PARAMETER = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_KEEP_EMPTY_EXCEPTION = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.
     */
    @Deprecated
    public boolean JD_KEEP_EMPTY_RETURN = true;

    /**
     * @deprecated Use JavaCodeStyleSettings.JD_LEADING_ASTERISKS_ARE_ENABLED
     */
    @Deprecated
    public boolean JD_LEADING_ASTERISKS_ARE_ENABLED = true;
    /**
     * @deprecated Use JavaCodeStyleSettings.JD_PRESERVE_LINE_FEEDS
     */
    @Deprecated
    public boolean JD_PRESERVE_LINE_FEEDS;
    /**
     * @deprecated Use JavaCodeStyleSettings.JD_PARAM_DESCRIPTION_ON_NEW_LINE
     */
    @Deprecated
    public boolean JD_PARAM_DESCRIPTION_ON_NEW_LINE;
    /**
     * @deprecated Use JavaCodeStyleSettings.JD_INDENT_ON_CONTINUATION
     */
    @Deprecated
    public boolean JD_INDENT_ON_CONTINUATION = false;

// endregion

// region HTML formatting options (legacy)

    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_KEEP_WHITESPACES;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public int HTML_ATTRIBUTE_WRAP = CommonCodeStyleSettings.WRAP_AS_NEEDED;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public int HTML_TEXT_WRAP = CommonCodeStyleSettings.WRAP_AS_NEEDED;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_KEEP_LINE_BREAKS = true;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_KEEP_LINE_BREAKS_IN_TEXT = true;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public int HTML_KEEP_BLANK_LINES = 2;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_ALIGN_ATTRIBUTES = true;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_ALIGN_TEXT;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_SPACE_AROUND_EQUALITY_IN_ATTRINUTE;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_SPACE_AFTER_TAG_NAME;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_SPACE_INSIDE_EMPTY_TAG;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public String HTML_ELEMENTS_TO_INSERT_NEW_LINE_BEFORE = "body,div,p,form,h1,h2,h3";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public String HTML_ELEMENTS_TO_REMOVE_NEW_LINE_BEFORE = "br";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public String HTML_DO_NOT_INDENT_CHILDREN_OF = "html,body,thead,tbody,tfoot";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public int HTML_DO_NOT_ALIGN_CHILDREN_OF_MIN_LINES;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public String HTML_KEEP_WHITESPACES_INSIDE = "span,pre,textarea";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    @SuppressWarnings("SpellCheckingInspection")
    public String HTML_INLINE_ELEMENTS =
        "a,abbr,acronym,b,basefont,bdo,big,br,cite,cite,code,dfn,em,font,i,img,input,kbd," +
            "label,q,s,samp,select,span,strike,strong,sub,sup,textarea,tt,u,var";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public String HTML_DONT_ADD_BREAKS_IF_INLINE_CONTENT = "title,h1,h2,h3,h4,h5,h6,p";
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public QuoteStyle HTML_QUOTE_STYLE = QuoteStyle.Double;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public boolean HTML_ENFORCE_QUOTES = false;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public HtmlTagNewLineStyle HTML_NEWLINE_BEFORE_FIRST_ATTRIBUTE = HtmlTagNewLineStyle.Never;
    /**
     * @deprecated Use HtmlCodeStyleSettings
     */
    @Deprecated
    public HtmlTagNewLineStyle HTML_NEWLINE_AFTER_LAST_ATTRIBUTE = HtmlTagNewLineStyle.Never;

// endregion

    @Deprecated
    public boolean JSP_PREFER_COMMA_SEPARATED_IMPORT_LIST;

    //----------------------------------------------------------------------------------------

    // region Formatter control

    public boolean FORMATTER_TAGS_ENABLED;
    public String FORMATTER_ON_TAG = "@formatter:on";
    public String FORMATTER_OFF_TAG = "@formatter:off";

    public volatile boolean FORMATTER_TAGS_ACCEPT_REGEXP;
    private volatile Pattern myFormatterOffPattern;
    private volatile Pattern myFormatterOnPattern;

    public @Nullable Pattern getFormatterOffPattern() {
        if (myFormatterOffPattern == null && FORMATTER_TAGS_ENABLED && FORMATTER_TAGS_ACCEPT_REGEXP) {
            myFormatterOffPattern = getPatternOrDisableRegexp(FORMATTER_OFF_TAG);
        }
        return myFormatterOffPattern;
    }

    public void setFormatterOffPattern(@Nullable Pattern formatterOffPattern) {
        myFormatterOffPattern = formatterOffPattern;
    }

    public @Nullable Pattern getFormatterOnPattern() {
        if (myFormatterOnPattern == null && FORMATTER_TAGS_ENABLED && FORMATTER_TAGS_ACCEPT_REGEXP) {
            myFormatterOnPattern = getPatternOrDisableRegexp(FORMATTER_ON_TAG);
        }
        return myFormatterOnPattern;
    }

    public void setFormatterOnPattern(@Nullable Pattern formatterOnPattern) {
        myFormatterOnPattern = formatterOnPattern;
    }

    private @Nullable Pattern getPatternOrDisableRegexp(String markerText) {
        try {
            return Pattern.compile(markerText);
        }
        catch (PatternSyntaxException pse) {
            LOG.error("Loaded regexp pattern is invalid: '" + markerText + "', error message: " + pse.getMessage());
            FORMATTER_TAGS_ACCEPT_REGEXP = false;
            return null;
        }
    }

    // endregion

    //----------------------------------------------------------------------------------------

    private CodeStyleSettings myParentSettings;
    private boolean myLoadedAdditionalIndentOptions;

    private Collection<CustomCodeStyleSettings> getCustomSettingsValues() {
        synchronized (myCustomSettings) {
            return Collections.unmodifiableCollection(myCustomSettings.values());
        }
    }

    private static void setVersion(Element element, int version) {
        element.setAttribute(VERSION_ATTR, Integer.toString(version));
    }

    private static int getVersion(Element element) {
        String versionStr = element.getAttributeValue(VERSION_ATTR);
        if (versionStr == null) {
            return 0;
        }
        else {
            try {
                return Integer.parseInt(versionStr);
            }
            catch (NumberFormatException nfe) {
                return CURR_VERSION;
            }
        }
    }

    /**
     * Reads everything but the languages described by {@link LanguageCodeStyleProvider}, these are kept as unknown ones.
     *
     * @see #loadState
     */
    @Override
    public void readExternal(Element element) throws InvalidDataException {
        myVersion = getVersion(element);
        notifySettingsBeforeLoading();
        DefaultJDOMExternalizer.readExternal(this, element);
        if (LAYOUT_STATIC_IMPORTS_SEPARATELY) {
            // add <all other static imports> entry if there is none
            boolean found = false;
            for (PackageEntry entry : IMPORT_LAYOUT_TABLE.getEntries()) {
                if (entry == PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                PackageEntry last =
                    IMPORT_LAYOUT_TABLE.getEntryCount() == 0 ? null : IMPORT_LAYOUT_TABLE.getEntryAt(IMPORT_LAYOUT_TABLE.getEntryCount() - 1);
                if (last != PackageEntry.BLANK_LINE_ENTRY) {
                    IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.BLANK_LINE_ENTRY);
                }
                IMPORT_LAYOUT_TABLE.addEntry(PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY);
            }
        }

        myRepeatAnnotations.clear();
        Element annotations = element.getChild(REPEAT_ANNOTATIONS);
        if (annotations != null) {
            for (Element anno : annotations.getChildren("ANNO")) {
                myRepeatAnnotations.add(anno.getAttributeValue("name"));
            }
        }

        UnknownElementCollector unknownElementCollector = new UnknownElementCollector();
        for (CustomCodeStyleSettings settings : getCustomSettingsValues()) {
            settings.getKnownTagNames().forEach(unknownElementCollector::addKnownName);
            settings.readExternal(element);
        }

        unknownElementCollector.addKnownName(ADDITIONAL_INDENT_OPTIONS);
        List<Element> list = element.getChildren(ADDITIONAL_INDENT_OPTIONS);
        for (Element additionalIndentElement : list) {
            String fileTypeId = additionalIndentElement.getAttributeValue(FILETYPE);
            if (!StringUtil.isEmpty(fileTypeId)) {
                FileType target = FileTypeRegistry.getInstance().getFileTypeByExtension(fileTypeId);
                if (UnknownFileType.INSTANCE == target || PlainTextFileType.INSTANCE == target || target.getDefaultExtension().isEmpty()) {
                    target = new TempFileType(fileTypeId);
                }

                CommonCodeStyleSettings.IndentOptions options = getDefaultIndentOptions(target);
                options.readExternal(additionalIndentElement);
                registerAdditionalIndentOptions(target, options);
            }
        }

        unknownElementCollector.addKnownName(CommonCodeStyleSettingsManager.COMMON_SETTINGS_TAG);
        myCommonSettingsManager.readExternal(element);

        myUnknownElementWriter = unknownElementCollector.createWriter(element);

        if (USE_SAME_INDENTS) {
            IGNORE_SAME_INDENTS_FOR_LANGUAGES = true;
        }

        mySoftMargins.deserializeFrom(element);
        myExcludedFiles.deserializeFrom(element);

        migrateLegacySettings();
        notifySettingsLoaded();
    }

    /**
     * Writes everything but the languages described by {@link LanguageCodeStyleProvider}.
     *
     * @see #getState
     */
    @Override
    public void writeExternal(Element element) throws WriteExternalException {
        setVersion(element, myVersion);
        CodeStyleSettings parentSettings = new CodeStyleSettings();
        DefaultJDOMExternalizer.writeExternal(this, element, new DifferenceFilter<>(this, parentSettings));
        mySoftMargins.serializeInto(element);
        myExcludedFiles.serializeInto(element);

        myUnknownElementWriter.write(element, getCustomSettingsValues(), CustomCodeStyleSettings::getTagName, settings -> {
            CustomCodeStyleSettings parentCustomSettings = parentSettings.getCustomSettings(settings.getClass());
            settings.writeExternal(element, parentCustomSettings);
        });

        if (!myAdditionalIndentOptions.isEmpty()) {
            FileType[] fileTypes = myAdditionalIndentOptions.keySet().toArray(FileType.EMPTY_ARRAY);
            Arrays.sort(fileTypes, Comparator.comparing(FileType::getDefaultExtension));
            for (FileType fileType : fileTypes) {
                Element additionalIndentOptions = new Element(ADDITIONAL_INDENT_OPTIONS);
                myAdditionalIndentOptions.get(fileType).serialize(additionalIndentOptions, getDefaultIndentOptions(fileType));
                additionalIndentOptions.setAttribute(FILETYPE, fileType.getDefaultExtension());
                if (!additionalIndentOptions.getChildren().isEmpty()) {
                    element.addContent(additionalIndentOptions);
                }
            }
        }

        myCommonSettingsManager.writeExternal(element);
        if (!myRepeatAnnotations.isEmpty()) {
            Element annos = new Element(REPEAT_ANNOTATIONS);
            for (String annotation : myRepeatAnnotations) {
                annos.addContent(new Element("ANNO").setAttribute("name", annotation));
            }
            element.addContent(annos);
        }
    }

    private static CommonCodeStyleSettings.IndentOptions getDefaultIndentOptions(FileType fileType) {
        for (FileTypeIndentOptionsProvider provider : FileTypeIndentOptionsProvider.EP_NAME.getExtensionList()) {
            if (provider.getFileType().equals(fileType)) {
                return getFileTypeIndentOptions(provider);
            }
        }
        return new CommonCodeStyleSettings.IndentOptions();
    }

    @Override
    public CommonCodeStyleSettings.@Nullable IndentOptions getIndentOptions() {
        return OTHER_INDENT_OPTIONS;
    }

    /**
     * If the file type has an associated language and language indent options are defined, returns these options. Otherwise attempts to find
     * indent options from {@code FileTypeIndentOptionsProvider}. If none are found, other indent options are returned.
     *
     * @param fileType The file type to search indent options for.
     * @return File type indent options or {@code OTHER_INDENT_OPTIONS}.
     * @see FileTypeIndentOptionsProvider
     * @see LanguageCodeStyleSettingsProvider
     */
    public CommonCodeStyleSettings.IndentOptions getIndentOptions(@Nullable FileType fileType) {
        CommonCodeStyleSettings.IndentOptions indentOptions = getLanguageIndentOptions(fileType);
        if (indentOptions != null) {
            return indentOptions;
        }

        if (USE_SAME_INDENTS || fileType == null) {
            return OTHER_INDENT_OPTIONS;
        }

        if (!myLoadedAdditionalIndentOptions) {
            loadAdditionalIndentOptions();
        }
        indentOptions = myAdditionalIndentOptions.get(fileType);
        if (indentOptions != null) {
            return indentOptions;
        }

        return OTHER_INDENT_OPTIONS;
    }

    /**
     * If the document has an associated PsiFile, returns options for this file. Otherwise attempts to find associated VirtualFile and
     * return options for corresponding FileType. If none are found, other indent options are returned.
     *
     * @param project  The project in which PsiFile should be searched.
     * @param document The document to search indent options for.
     * @return Indent options from the indent options providers or file type indent options or {@code OTHER_INDENT_OPTIONS}.
     * @see FileIndentOptionsProvider
     * @see FileTypeIndentOptionsProvider
     * @see LanguageCodeStyleSettingsProvider
     */
    @RequiredReadAction
    public CommonCodeStyleSettings.IndentOptions getIndentOptionsByDocument(@Nullable Project project, Document document) {
        PsiFile file = project != null ? PsiDocumentManager.getInstance(project).getPsiFile(document) : null;
        if (file != null) {
            return getIndentOptionsByFile(file);
        }

        VirtualFile vFile = FileDocumentManager.getInstance().getFile(document);
        FileType fileType = vFile != null ? vFile.getFileType() : null;
        return getIndentOptions(fileType);
    }

    @RequiredReadAction
    public CommonCodeStyleSettings.IndentOptions getIndentOptionsByFile(@Nullable PsiFile file) {
        return getIndentOptionsByFile(file, null);
    }

    @RequiredReadAction
    public CommonCodeStyleSettings.IndentOptions getIndentOptionsByFile(@Nullable PsiFile file, @Nullable TextRange formatRange) {
        return getIndentOptionsByFile(file, formatRange, false, null);
    }

    /**
     * Retrieves indent options for PSI file from an associated document or (if not defined in the document) from file indent options
     * providers.
     *
     * @param file              The PSI file to retrieve options for.
     * @param formatRange       The text range within the file for formatting purposes or null if there is either no specific range or multiple
     *                          ranges. If the range covers the entire file (full reformat), options stored in the document are ignored and
     *                          indent options are taken from file indent options providers.
     * @param ignoreDocOptions  Ignore options stored in the document and use file indent options providers even if there is no text range
     *                          or the text range doesn't cover the entire file.
     * @param providerProcessor A callback object containing a reference to indent option provider which has returned indent options.
     * @return Indent options from the associated document or file indent options providers.
     * @see FileIndentOptionsProvider
     */
    @RequiredReadAction
    public CommonCodeStyleSettings.IndentOptions getIndentOptionsByFile(
        @Nullable PsiFile file,
        @Nullable TextRange formatRange,
        boolean ignoreDocOptions,
        @Nullable Consumer<FileIndentOptionsProvider> providerProcessor
    ) {
        if (file != null && file.isValid() && myFileLayer != null && myFileLayer.hasIndents(file.getLanguage())) {
            return getOwnIndentOptions(file);
        }
        else if (file != null && file.isValid()) {
            boolean isFullReformat = isFileFullyCoveredByRange(file, formatRange);
            if (!ignoreDocOptions && !isFullReformat) {
                CommonCodeStyleSettings.IndentOptions options = CommonCodeStyleSettings.IndentOptions.retrieveFromAssociatedDocument(file);
                if (options != null) {
                    FileIndentOptionsProvider provider = options.getFileIndentOptionsProvider();
                    if (providerProcessor != null && provider != null) {
                        providerProcessor.accept(provider);
                    }
                    return options;
                }
            }

            for (FileIndentOptionsProvider provider : FileIndentOptionsProvider.EP_NAME.getExtensionList()) {
                if (!isFullReformat || provider.useOnFullReformat()) {
                    CommonCodeStyleSettings.IndentOptions indentOptions = provider.getIndentOptions(this, file);
                    if (indentOptions != null) {
                        if (providerProcessor != null) {
                            providerProcessor.accept(provider);
                        }
                        indentOptions.setFileIndentOptionsProvider(provider);
                        logIndentOptions(file, provider, indentOptions);
                        return indentOptions;
                    }
                }
            }

            return getOwnIndentOptions(file);
        }
        else {
            return OTHER_INDENT_OPTIONS;
        }
    }

    @RequiredReadAction
    private CommonCodeStyleSettings.IndentOptions getOwnIndentOptions(PsiFile file) {
        Language language = LanguageUtil.getLanguageForPsi(file.getProject(), file.getVirtualFile());
        if (language != null) {
            CommonCodeStyleSettings.IndentOptions options = getIndentOptions(language);
            if (options != null) {
                return options;
            }
        }
        return getIndentOptions(file.getFileType());
    }

    @RequiredReadAction
    private static boolean isFileFullyCoveredByRange(PsiFile file, @Nullable TextRange formatRange) {
        return formatRange != null && file.getTextRange().equals(formatRange);
    }

    @RequiredReadAction
    private static void logIndentOptions(
        PsiFile file,
        FileIndentOptionsProvider provider,
        CommonCodeStyleSettings.IndentOptions options
    ) {
        LOG.debug(
            "Indent options returned by " + provider.getClass().getName() +
                " for " + file.getName() +
                ": indent size=" + options.INDENT_SIZE +
                ", use tabs=" + options.USE_TAB_CHARACTER +
                ", tab size=" + options.TAB_SIZE
        );
    }

    private CommonCodeStyleSettings.@Nullable IndentOptions getLanguageIndentOptions(@Nullable FileType fileType) {
        return fileType instanceof LanguageFileType languageFileType ? getIndentOptions(languageFileType.getLanguage()) : null;
    }

    /**
     * Returns language indent options or, if the language doesn't have any options of its own, indent options configured for other file
     * types.
     *
     * @param language The language to get indent options for.
     * @return Language indent options.
     */
    public CommonCodeStyleSettings.IndentOptions getLanguageIndentOptions(Language language) {
        CommonCodeStyleSettings.IndentOptions langOptions = getIndentOptions(language);
        return langOptions != null ? langOptions : OTHER_INDENT_OPTIONS;
    }

    private CommonCodeStyleSettings.@Nullable IndentOptions getIndentOptions(Language lang) {
        CommonCodeStyleSettings settings = findCommonSettings(lang);
        return settings != null ? settings.getIndentOptions() : null;
    }

    public boolean isSmartTabs(FileType fileType) {
        return getIndentOptions(fileType).SMART_TABS;
    }

    public int getIndentSize(FileType fileType) {
        return getIndentOptions(fileType).INDENT_SIZE;
    }

    public int getContinuationIndentSize(FileType fileType) {
        return getIndentOptions(fileType).CONTINUATION_INDENT_SIZE;
    }

    public int getTabSize(FileType fileType) {
        return getIndentOptions(fileType).TAB_SIZE;
    }

    public boolean useTabCharacter(FileType fileType) {
        return getIndentOptions(fileType).USE_TAB_CHARACTER;
    }

    public static class TypeToNameMap implements JDOMExternalizable {
        private final List<String> myPatterns = new ArrayList<>();
        private final List<String> myNames = new ArrayList<>();

        public void addPair(String pattern, String name) {
            myPatterns.add(pattern);
            myNames.add(name);
        }

        public String nameByType(String type) {
            for (int i = 0; i < myPatterns.size(); i++) {
                String pattern = myPatterns.get(i);
                if (StringUtil.startsWithChar(pattern, '*')) {
                    if (type.endsWith(pattern.substring(1))) {
                        return myNames.get(i);
                    }
                }
                else {
                    if (type.equals(pattern)) {
                        return myNames.get(i);
                    }
                }
            }
            return null;
        }

        @Override
        public void readExternal(Element element) throws InvalidDataException {
            myPatterns.clear();
            myNames.clear();
            for (Object o : element.getChildren("pair")) {
                Element e = (Element)o;

                String pattern = e.getAttributeValue("type");
                String name = e.getAttributeValue("name");
                if (pattern == null || name == null) {
                    throw new InvalidDataException();
                }
                myPatterns.add(pattern);
                myNames.add(name);
            }
        }

        @Override
        public void writeExternal(Element parentNode) throws WriteExternalException {
            for (int i = 0; i < myPatterns.size(); i++) {
                String pattern = myPatterns.get(i);
                String name = myNames.get(i);
                Element element = new Element("pair");
                parentNode.addContent(element);
                element.setAttribute("type", pattern);
                element.setAttribute("name", name);
            }
        }

        public void copyFrom(TypeToNameMap from) {
            assert from != this;
            myPatterns.clear();
            myPatterns.addAll(from.myPatterns);
            myNames.clear();
            myNames.addAll(from.myNames);
        }

        @Override
        public boolean equals(@Nullable Object obj) {
            return obj == this
                || obj instanceof TypeToNameMap that && myPatterns.equals(that.myPatterns) && myNames.equals(that.myNames);
        }

        @Override
        public int hashCode() {
            int code = 0;
            for (String myPattern : myPatterns) {
                code += myPattern.hashCode();
            }
            for (String myName : myNames) {
                code += myName.hashCode();
            }
            return code;
        }
    }

    private void registerAdditionalIndentOptions(FileType fileType, CommonCodeStyleSettings.IndentOptions options) {
        boolean exist = false;
        for (FileType existing : myAdditionalIndentOptions.keySet()) {
            if (Comparing.strEqual(existing.getDefaultExtension(), fileType.getDefaultExtension())) {
                exist = true;
                break;
            }
        }

        if (!exist) {
            myAdditionalIndentOptions.put(fileType, options);
        }
    }

    private void loadAdditionalIndentOptions() {
        synchronized (myAdditionalIndentOptions) {
            myLoadedAdditionalIndentOptions = true;
            for (FileTypeIndentOptionsProvider provider : FileTypeIndentOptionsProvider.EP_NAME.getExtensionList()) {
                if (!myAdditionalIndentOptions.containsKey(provider.getFileType())) {
                    registerAdditionalIndentOptions(provider.getFileType(), getFileTypeIndentOptions(provider));
                }
            }
        }
    }

    private static CommonCodeStyleSettings.IndentOptions getFileTypeIndentOptions(FileTypeIndentOptionsProvider provider) {
        try {
            return provider.createIndentOptions();
        }
        catch (AbstractMethodError error) {
            LOG.error("Plugin uses obsolete API.", new ExtensionException(provider.getClass()));
            return new CommonCodeStyleSettings.IndentOptions();
        }
    }

    @TestOnly
    public void clearCodeStyleSettings() {
        CodeStyleSettings cleanSettings = new CodeStyleSettings();
        copyFrom(cleanSettings);
        myAdditionalIndentOptions.clear(); //hack
        myLoadedAdditionalIndentOptions = false;
    }

    private static class TempFileType implements FileType {
        private final String myExtension;

        private TempFileType(String extension) {
            myExtension = extension;
        }

        @Override
        public String getId() {
            return "TempFileType";
        }

        @Override
        public LocalizeValue getDescription() {
            return LocalizeValue.of("TempFileType");
        }

        @Override
        public String getDefaultExtension() {
            return myExtension;
        }

        @Override
        public Image getIcon() {
            return null;
        }

        @Override
        public boolean isBinary() {
            return false;
        }

        @Override
        public boolean isReadOnly() {
            return false;
        }

        @Override
        public String getCharset(VirtualFile file, byte[] content) {
            return null;
        }
    }

    /**
     * Attempts to get language-specific common settings from {@code LanguageCodeStyleSettingsProvider}.
     *
     * @param lang The language to get settings for.
     * @return If the provider for the language exists and is able to create language-specific default settings
     * ({@code LanguageCodeStyleSettingsProvider.getDefaultCommonSettings()} doesn't return null)
     * returns the instance of settings for this language. Otherwise returns new instance of common code style settings
     * with default values.
     */
    public CommonCodeStyleSettings getCommonSettings(@Nullable Language lang) {
        CommonCodeStyleSettings settings = findCommonSettings(lang);
        if (settings == null) {
            settings = myCommonSettingsManager.getDefaults();
            //if (lang != null) {
            //  LOG.warn("Common code style settings for language '" + lang.getDisplayName() + "' not found, using defaults.");
            //}
        }
        return settings;
    }

    /**
     * @param languageId The language id.
     * @return Language-specific code style settings or shared settings if not found.
     * @see CommonCodeStyleSettingsManager#getCommonSettings
     */
    public CommonCodeStyleSettings getCommonSettings(String languageId) {
        return myCommonSettingsManager.getCommonSettings(languageId);
    }

    /**
     * Retrieves right margin for the given language. The language may overwrite default RIGHT_MARGIN value with its own RIGHT_MARGIN
     * in language's CommonCodeStyleSettings instance.
     *
     * @param language The language to get right margin for or null if root (default) right margin is requested.
     * @return The right margin for the language if it is defined (not null) and its settings contain non-negative margin. Root (default)
     * margin otherwise (CodeStyleSettings.RIGHT_MARGIN).
     */
    public int getRightMargin(@Nullable Language language) {
        if (language != null) {
            CommonCodeStyleSettings langSettings = findCommonSettings(language);
            if (langSettings != null) {
                if (langSettings.RIGHT_MARGIN >= 0) {
                    return langSettings.RIGHT_MARGIN;
                }
            }
        }
        return getDefaultRightMargin();
    }

    /**
     * Assigns another right margin for the language or (if it is null) to root (default) margin.
     *
     * @param language    The language to assign the right margin to or null if root (default) right margin is to be changed.
     * @param rightMargin New right margin.
     */
    public void setRightMargin(@Nullable Language language, int rightMargin) {
        if (language != null) {
            CommonCodeStyleSettings langSettings = findCommonSettings(language);
            if (langSettings != null) {
                langSettings.RIGHT_MARGIN = rightMargin;
                return;
            }
        }
        setDefaultRightMargin(rightMargin);
    }

    @SuppressWarnings("deprecation")
    public int getDefaultRightMargin() {
        return RIGHT_MARGIN;
    }

    @SuppressWarnings("deprecation")
    public void setDefaultRightMargin(int rightMargin) {
        RIGHT_MARGIN = rightMargin;
    }

    /**
     * Defines whether or not wrapping should occur when typing reaches right margin.
     *
     * @param language The language to check the option for or null for a global option.
     * @return True if wrapping on right margin is enabled.
     */
    public boolean isWrapOnTyping(@Nullable Language language) {
        if (language != null) {
            CommonCodeStyleSettings langSettings = findCommonSettings(language);
            if (langSettings != null) {
                if (langSettings.WRAP_ON_TYPING != CommonCodeStyleSettings.WrapOnTyping.DEFAULT.intValue) {
                    return langSettings.WRAP_ON_TYPING == CommonCodeStyleSettings.WrapOnTyping.WRAP.intValue;
                }
            }
        }
        return WRAP_WHEN_TYPING_REACHES_RIGHT_MARGIN;
    }

    public enum HtmlTagNewLineStyle {
        Never("Never"),
        WhenMultiline("When multiline");

        public final String description;

        HtmlTagNewLineStyle(String description) {
            this.description = description;
        }

        @Override
        public String toString() {
            return description;
        }
    }

    public enum QuoteStyle {
        Single("'"),
        Double("\""),
        None("");

        public final String quote;

        QuoteStyle(String quote) {
            this.quote = quote;
        }
    }

    @Override
    @SuppressWarnings("EqualsHashCode")
    public boolean equals(@Nullable Object obj) {
        if (obj == this) {
            return true;
        }
        return obj instanceof CodeStyleSettings that
            // first: takes what the old settings keep for the described languages out of them
            && equalsValues(that)
            && ReflectionUtil.comparePublicNonFinalFields(this, obj)
            && mySoftMargins.equals(that.mySoftMargins)
            && myExcludedFiles.equals(that.getExcludedFiles())
            && OTHER_INDENT_OPTIONS.equals(that.OTHER_INDENT_OPTIONS)
            && myCommonSettingsManager.equals(that.myCommonSettingsManager)
            && equalsCustomSettings(that);
    }

    private boolean equalsValues(CodeStyleSettings that) {
        for (CodeStyleDescription description : CodeStyleDescription.getAll()) {
            if (!getValues(description).isSame(that.getValues(description))) {
                return false;
            }
        }
        return true;
    }

    private boolean equalsCustomSettings(CodeStyleSettings that) {
        for (CustomCodeStyleSettings customSettings : myCustomSettings.values()) {
            if (!customSettings.equals(that.getCustomSettings(customSettings.getClass()))) {
                return false;
            }
        }
        return true;
    }

    public static CodeStyleSettings getDefaults() {
        if (myDefaults == null) {
            myDefaults = new CodeStyleSettings();
        }
        return myDefaults;
    }

    private void migrateLegacySettings() {
        if (myVersion < CURR_VERSION) {
            for (CustomCodeStyleSettings settings : myCustomSettings.values()) {
                settings.importLegacySettings(this);
            }
            myVersion = CURR_VERSION;
        }
    }

    private void notifySettingsBeforeLoading() {
        JBIterable.from(myCustomSettings.values()).forEach(CustomCodeStyleSettings::beforeLoading);
    }

    private void notifySettingsLoaded() {
        JBIterable.from(myCustomSettings.values()).forEach(CustomCodeStyleSettings::afterLoaded);
    }

    @SuppressWarnings("deprecation")
    public void resetDeprecatedFields() {
        CodeStyleSettings defaults = getDefaults();
        ReflectionUtil.copyFields(this.getClass().getFields(), defaults, this, new DifferenceFilter<>(this, defaults) {
            @Override
            public boolean test(Field field) {
                return field.getAnnotation(Deprecated.class) != null;
            }
        });
        IMPORT_LAYOUT_TABLE.copyFrom(defaults.IMPORT_LAYOUT_TABLE);
        PACKAGES_TO_USE_IMPORT_ON_DEMAND.copyFrom(defaults.PACKAGES_TO_USE_IMPORT_ON_DEMAND);
        myRepeatAnnotations.clear();
    }

    public int getVersion() {
        return myVersion;
    }

    /**
     * Returns soft margins (visual indent guides positions) for the language. If language settings do not exists or language soft margins are
     * empty, default (root) soft margins are returned.
     *
     * @param language The language to retrieve soft margins for or {@code null} for default soft margins.
     * @return Language or default soft margins.
     * @see #getDefaultSoftMargins()
     */
    public List<Integer> getSoftMargins(@Nullable Language language) {
        if (language != null) {
            CommonCodeStyleSettings languageSettings = findCommonSettings(language);
            if (languageSettings != null && !languageSettings.getSoftMargins().isEmpty()) {
                return languageSettings.getSoftMargins();
            }
        }
        return getDefaultSoftMargins();
    }

    /**
     * Set soft margins (visual indent guides) for the language. Note: language code style settings must exist.
     *
     * @param language    The language to set soft margins for.
     * @param softMargins The soft margins to set.
     */
    public void setSoftMargins(Language language, List<Integer> softMargins) {
        CommonCodeStyleSettings languageSettings = findCommonSettings(language);
        assert languageSettings != null : "Settings for language " + language.getID() + " do not exist";
        languageSettings.setSoftMargins(softMargins);
    }

    /**
     * @return Default (root) soft margins used for languages not defining them explicitly.
     */
    public List<Integer> getDefaultSoftMargins() {
        return mySoftMargins.getValues();
    }

    /**
     * Sets the default soft margins used for languages not defining them explicitly.
     *
     * @param softMargins The default soft margins.
     */
    public void setDefaultSoftMargins(List<Integer> softMargins) {
        mySoftMargins.setValues(softMargins);
    }

    public ExcludedFiles getExcludedFiles() {
        return myExcludedFiles;
    }

    public SimpleModificationTracker getModificationTracker() {
        return myModificationTracker;
    }
}
