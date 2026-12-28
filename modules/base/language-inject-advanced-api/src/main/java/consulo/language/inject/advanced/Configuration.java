/*
 * Copyright 2006 Sascha Weinreuter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.language.inject.advanced;

import consulo.application.Application;
import consulo.application.util.ConcurrentFactoryMap;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.util.ModificationTracker;
import consulo.component.util.PluginExceptionUtil;
import consulo.fileEditor.util.FileContentUtil;
import consulo.language.Language;
import consulo.language.editor.WriteCommandAction;
import consulo.language.inject.advanced.internal.ApplicationInjectionConfiguration;
import consulo.language.inject.advanced.internal.ProjectInjectionConfiguration;
import consulo.language.psi.*;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.GlobalUndoableAction;
import consulo.undoRedo.ProjectUndoManager;
import consulo.undoRedo.UndoConfirmationPolicy;
import consulo.undoRedo.UndoableAction;
import consulo.util.collection.*;
import consulo.util.jdom.JDOMUtil;
import consulo.util.lang.Comparing;
import consulo.util.lang.ControlFlowException;
import consulo.util.lang.Pair;
import consulo.util.lang.lazy.LazyValue;
import consulo.util.xml.serializer.JDOMExternalizerUtil;
import org.jdom.Document;
import org.jdom.Element;
import org.jdom.JDOMException;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Configuration that holds configured xml tag, attribute and method parameter
 * injection settings as well as the annotations to use for injection, pattern
 * validation and for substituting non-compile time constant expression.
 * <p>
 * Making it a service may result in FileContentUtil.reparseFiles at a random loading moment which may cause
 * mysterious PSI validity losses
 */
public class Configuration implements PersistentStateComponent<Element>, ModificationTracker {
    private static final Logger LOG = Logger.getInstance(Configuration.class);

    private static final Predicate<BaseInjection> LANGUAGE_INJECTION_CONDITION =
        o -> Language.findLanguageByID(o.getInjectedLanguageId()) != null;

    public enum InstrumentationType {
        NONE,
        ASSERT,
        EXCEPTION
    }

    public enum DfaOption {
        OFF,
        RESOLVE,
        ASSIGNMENTS,
        DFA
    }

    
    public static Configuration getInstance() {
        return Application.get().getInstance(ApplicationInjectionConfiguration.class);
    }

    
    public static Configuration getProjectInstance(Project project) {
        return project.getInstance(ProjectInjectionConfiguration.class);
    }

    public static final String COMPONENT_NAME = "LanguageInjectionConfiguration";

    // element names
    private static final String INSTRUMENTATION_TYPE_NAME = "INSTRUMENTATION";
    private static final String LANGUAGE_ANNOTATION_NAME = "LANGUAGE_ANNOTATION";
    private static final String PATTERN_ANNOTATION_NAME = "PATTERN_ANNOTATION";
    private static final String SUBST_ANNOTATION_NAME = "SUBST_ANNOTATION";
    private static final String RESOLVE_REFERENCES = "RESOLVE_REFERENCES";
    private static final String LOOK_FOR_VAR_ASSIGNMENTS = "LOOK_FOR_VAR_ASSIGNMENTS";
    private static final String USE_DFA_IF_AVAILABLE = "USE_DFA_IF_AVAILABLE";
    private static final String INCLUDE_UNCOMPUTABLES_AS_LITERALS = "INCLUDE_UNCOMPUTABLES_AS_LITERALS";
    private static final String SOURCE_MODIFICATION_ALLOWED = "SOURCE_MODIFICATION_ALLOWED";

    private final Map<String, List<BaseInjection>> myInjections =
        ConcurrentFactoryMap.createMap(it -> Lists.newLockFreeCopyOnWriteList());

    public Collection<BaseInjection> getAllInjections() {
        ArrayList<BaseInjection> injections = new ArrayList<>();
        for (List<BaseInjection> list : myInjections.values()) {
            injections.addAll(list);
        }
        return injections;
    }

    private Supplier<MultiMap<String, BaseInjection>> myInjectionsById = LazyValue.notNullWithModCount(
        () -> {
            MultiMap<String, BaseInjection> map = new MultiMap<>();
            for (BaseInjection injection : getAllInjections()) {
                map.putValue(injection.getInjectedLanguageId(), injection);
            }
            return map;
        },
        this::getModificationCount
    );

    private volatile long myModificationCount;

    public Configuration() {
    }

    public AdvancedConfiguration getAdvancedConfiguration() {
        throw new UnsupportedOperationException("getAdvancedConfiguration should not be called");
    }

    @Override
    public void loadState(Element element) {
        myInjections.clear();
        Map<String, LanguageInjectionSupport> supports = new HashMap<>();
        for (LanguageInjectionSupport support : InjectorUtils.getActiveInjectionSupports()) {
            supports.put(support.getId(), support);
        }
        for (Element child : element.getChildren("injection")) {
            String key = child.getAttributeValue("injector-id");
            LanguageInjectionSupport support = supports.get(key);
            BaseInjection injection = support == null ? new BaseInjection(key) : support.createInjection(child);
            injection.loadState(child);
            InjectionPlace[] places = dropKnownInvalidPlaces(injection.getInjectionPlaces());
            if (places != null) { // not all places were removed
                injection.setInjectionPlaces(places);
                myInjections.get(key).add(injection);
            }
        }
        importPlaces(getDefaultInjections());
        configurationModified();
    }

    private static @Nullable InjectionPlace[] dropKnownInvalidPlaces(InjectionPlace[] places) {
        InjectionPlace[] result = places;
        for (InjectionPlace place : places) {
            if (place.getText().contains("matches(\"[^${}/\\\\]+\")")) {
                result = ArrayUtil.remove(result, place);
            }
        }
        return places.length != 0 && result.length == 0 ? null : result;
    }

    private static boolean readBoolean(Element element, String key, boolean defValue) {
        String value = JDOMExternalizerUtil.readField(element, key);
        if (value == null) {
            return defValue;
        }
        return Boolean.parseBoolean(value);
    }

    public static List<BaseInjection> loadDefaultInjections() {
        ArrayList<Configuration> cfgList = new ArrayList<>();
        Application application = Application.get();

        application.getExtensionPoint(InjectionConfigProvider.class).forEachExtensionSafe(provider -> {
            try (InputStream inputStream = provider.openConfigFileStream()) {
                cfgList.add(load(inputStream));
            }
            catch (Throwable t) {
                if (t instanceof ControlFlowException) {
                    throw ControlFlowException.rethrow(t);
                }

                PluginExceptionUtil.logPluginError(LOG, t.getClass().getName(), t, provider.getClass());
            }
        });

        ArrayList<BaseInjection> defaultInjections = new ArrayList<>();
        for (String supportId : InjectorUtils.getActiveInjectionSupportIds()) {
            for (Configuration cfg : cfgList) {
                List<BaseInjection> imported = cfg.getInjections(supportId);
                defaultInjections.addAll(imported);
            }
        }
        return defaultInjections;
    }

    @Override
    public Element getState() {
        return getState(new Element(COMPONENT_NAME));
    }

    protected Element getState(Element element) {
        Comparator<BaseInjection> comparator = (o1, o2) -> Comparing.compare(o1.getDisplayName(), o2.getDisplayName());
        List<String> injectorIds = new ArrayList<>(myInjections.keySet());
        Collections.sort(injectorIds);
        List<BaseInjection> defaultInjections = getDefaultInjections();
        for (String key : injectorIds) {
            List<BaseInjection> injections = new ArrayList<>(new LinkedHashSet<>(myInjections.get(key)));
            List<BaseInjection> own = new ArrayList<>(injections);
            own.removeAll(defaultInjections);
            // a default one which shares a place with another injection is taken for the changed version of it when it is not stored
            injections.removeIf(injection -> !own.contains(injection) && own.stream().noneMatch(other -> sharePlace(injection, other)));
            injections.sort(comparator);
            for (BaseInjection injection : injections) {
                element.addContent(injection.getState());
            }
        }
        return element;
    }

    private static boolean sharePlace(BaseInjection injection, BaseInjection other) {
        return !Collections.disjoint(Arrays.asList(injection.getInjectionPlaces()), Arrays.asList(other.getInjectionPlaces()));
    }

    public List<BaseInjection> getDefaultInjections() {
        return Collections.emptyList();
    }

    public Collection<BaseInjection> getInjectionsByLanguageId(String languageId) {
        return myInjectionsById.get().get(languageId);
    }

    public static @Nullable Configuration load(InputStream is) throws IOException, JDOMException {
        try {
            Document document = JDOMUtil.loadDocument(is);
            ArrayList<Element> elements = new ArrayList<>();
            Element rootElement = document.getRootElement();
            Element state;
            if (rootElement.getName().equals(COMPONENT_NAME)) {
                state = rootElement;
            }
            else {
                elements.add(rootElement);
                //noinspection unchecked
                elements.addAll(rootElement.getChildren("component"));
                state = ContainerUtil.find(
                    elements,
                    element -> "component".equals(element.getName())
                        && COMPONENT_NAME.equals(element.getAttributeValue("name"))
                );
            }
            if (state != null) {
                Configuration cfg = new Configuration();
                cfg.loadState(state);
                return cfg;
            }
            return null;
        }
        finally {
            is.close();
        }
    }

    /**
     * Imports the default injections ({@link InjectionConfigProvider}s), like {@link #loadState}: for a component
     * without a stored state ({@link #afterLoad}).
     */
    protected final void importDefaultInjections() {
        importPlaces(getDefaultInjections());
        configurationModified();
    }

    private int importPlaces(List<BaseInjection> injections) {
        Map<String, Set<BaseInjection>> map = ContainerUtil.classify(injections.iterator(), BaseInjection::getSupportId);
        ArrayList<BaseInjection> originalInjections = new ArrayList<>();
        ArrayList<BaseInjection> newInjections = new ArrayList<>();
        for (String supportId : InjectorUtils.getActiveInjectionSupportIds()) {
            Set<BaseInjection> importingInjections = map.get(supportId);
            if (importingInjections == null) {
                continue;
            }
            importInjections(getInjections(supportId), importingInjections, originalInjections, newInjections);
        }
        if (!newInjections.isEmpty()) {
            configurationModified();
        }
        replaceInjections(newInjections, originalInjections, true);
        return newInjections.size();
    }

    public static void importInjections(
        Collection<BaseInjection> existingInjections,
        Collection<BaseInjection> importingInjections,
        Collection<BaseInjection> originalInjections,
        Collection<BaseInjection> newInjections
    ) {
        MultiValuesMap<InjectionPlace, BaseInjection> placeMap = new MultiValuesMap<>();
        for (BaseInjection existing : existingInjections) {
            for (InjectionPlace place : existing.getInjectionPlaces()) {
                placeMap.put(place, existing);
            }
        }
        main:
        for (BaseInjection other : importingInjections) {
            List<BaseInjection> matchingInjections = ContainerUtil.concat(
                other.getInjectionPlaces(),
                o -> {
                    Collection<BaseInjection> collection = placeMap.get(o);
                    return collection == null ? Collections.<BaseInjection>emptyList() : collection;
                }
            );
            if (matchingInjections.isEmpty()) {
                newInjections.add(other);
            }
            else {
                BaseInjection existing = null;
                for (BaseInjection injection : matchingInjections) {
                    if (injection.equals(other)) {
                        continue main;
                    }
                    if (existing == null && injection.sameLanguageParameters(other)) {
                        existing = injection;
                    }
                }
                if (existing == null) {
                    continue; // skip!! language changed
                }
                BaseInjection newInjection = existing.copy();
                newInjection.mergeOriginalPlacesFrom(other, true);
                if (!newInjection.equals(existing)) {
                    originalInjections.add(existing);
                    newInjections.add(newInjection);
                }
            }
        }
    }

    private void configurationModified() {
        myModificationCount++;
    }

    @Override
    public long getModificationCount() {
        return myModificationCount;
    }

    public @Nullable BaseInjection findExistingInjection(BaseInjection injection) {
        List<BaseInjection> list = getInjections(injection.getSupportId());
        for (BaseInjection cur : list) {
            if (cur.intersectsWith(injection)) {
                return cur;
            }
        }
        return null;
    }

    @RequiredUIAccess
    public boolean setHostInjectionEnabled(PsiLanguageInjectionHost host, Collection<String> languages, boolean enabled) {
        ArrayList<BaseInjection> originalInjections = new ArrayList<>();
        ArrayList<BaseInjection> newInjections = new ArrayList<>();
        for (LanguageInjectionSupport support : InjectorUtils.getActiveInjectionSupports()) {
            for (BaseInjection injection : getInjections(support.getId())) {
                if (!languages.contains(injection.getInjectedLanguageId())) {
                    continue;
                }
                boolean replace = false;
                ArrayList<InjectionPlace> newPlaces = new ArrayList<>();
                for (InjectionPlace place : injection.getInjectionPlaces()) {
                    if (place.isEnabled() != enabled && place.getElementPattern() != null
                        && (place.getElementPattern().accepts(host) || place.getElementPattern().accepts(host.getParent()))) {
                        newPlaces.add(place.enabled(enabled));
                        replace = true;
                    }
                    else {
                        newPlaces.add(place);
                    }
                }
                if (replace) {
                    originalInjections.add(injection);
                    BaseInjection newInjection = injection.copy();
                    newInjection.setInjectionPlaces(newPlaces.toArray(new InjectionPlace[newPlaces.size()]));
                    newInjections.add(newInjection);
                }
            }
        }
        if (!originalInjections.isEmpty()) {
            replaceInjectionsWithUndo(host.getProject(), newInjections, originalInjections, Collections.<PsiElement>emptyList());
            return true;
        }
        return false;
    }

    public void setInjections(Collection<BaseInjection> injections) {
        for (BaseInjection injection : injections) {
            myInjections.get(injection.getSupportId()).add(injection);
        }
    }

    /**
     * @param injectorId see {@link LanguageInjectionSupport#getId()}
     */
    public List<BaseInjection> getInjections(String injectorId) {
        return Collections.unmodifiableList(myInjections.get(injectorId));
    }

    @RequiredUIAccess
    public void replaceInjectionsWithUndo(
        Project project,
        List<? extends BaseInjection> newInjections,
        List<? extends BaseInjection> originalInjections,
        List<? extends PsiElement> psiElementsToRemove
    ) {
        replaceInjectionsWithUndo(
            project,
            newInjections,
            originalInjections,
            psiElementsToRemove,
            (add, remove) -> {
                replaceInjectionsWithUndoInner(add, remove);
                if (ContainerUtil.find(add, LANGUAGE_INJECTION_CONDITION) != null
                    || ContainerUtil.find(remove, LANGUAGE_INJECTION_CONDITION) != null) {
                    FileContentUtil.reparseOpenedFiles();
                }
            }
        );
    }

    protected void replaceInjectionsWithUndoInner(List<? extends BaseInjection> add, List<? extends BaseInjection> remove) {
        replaceInjections(add, remove, false);
    }

    @RequiredUIAccess
    public static <T> void replaceInjectionsWithUndo(
        final Project project,
        final T add,
        final T remove,
        final List<? extends PsiElement> psiElementsToRemove,
        final BiConsumer<T, T> actualProcessor
    ) {
        final UndoableAction action = new GlobalUndoableAction() {
            @Override
            public void undo() {
                actualProcessor.accept(remove, add);
            }

            @Override
            public void redo() {
                actualProcessor.accept(add, remove);
            }
        };
        final List<PsiFile> psiFiles = ContainerUtil.mapNotNull(
            psiElementsToRemove,
            psiAnnotation -> psiAnnotation instanceof PsiCompiledElement ? null : psiAnnotation.getContainingFile()
        );
        new WriteCommandAction.Simple(project, "Language Injection Configuration Update", PsiUtilCore.toPsiFileArray(psiFiles)) {
            @Override
            public void run() {
                for (PsiElement annotation : psiElementsToRemove) {
                    annotation.delete();
                }
                actualProcessor.accept(add, remove);
                ProjectUndoManager.getInstance(project).undoableActionPerformed(action);
            }

            @Override
            protected UndoConfirmationPolicy getUndoConfirmationPolicy() {
                return UndoConfirmationPolicy.REQUEST_CONFIRMATION;
            }
        }.execute();
    }

    public boolean replaceInjections(
        List<? extends BaseInjection> newInjections,
        List<? extends BaseInjection> originalInjections,
        boolean forceLevel
    ) {
        boolean changed = false;
        for (BaseInjection injection : originalInjections) {
            changed |= myInjections.get(injection.getSupportId()).remove(injection);
        }
        for (BaseInjection injection : newInjections) {
            changed |= myInjections.get(injection.getSupportId()).add(injection);
        }
        if (changed) {
            configurationModified();
        }
        return changed;
    }

    public static class AdvancedConfiguration {
        // runtime pattern validation instrumentation
        
        private InstrumentationType myInstrumentationType = InstrumentationType.ASSERT;

        // annotation class names
        
        private String myLanguageAnnotation;
        
        private String myPatternAnnotation;
        
        private String mySubstAnnotation;

        private boolean myIncludeUncomputablesAsLiterals;
        private DfaOption myDfaOption = DfaOption.RESOLVE;
        private boolean mySourceModificationAllowed;

        // cached annotation name pairs
        private Pair<String, ? extends Set<String>> myLanguageAnnotationPair;
        private Pair<String, ? extends Set<String>> myPatternAnnotationPair;

        private Pair<String, ? extends Set<String>> mySubstAnnotationPair;

        public AdvancedConfiguration() {
            setLanguageAnnotation("org.intellij.lang.annotations.Language");
            setPatternAnnotation("org.intellij.lang.annotations.Pattern");
            setSubstAnnotation("org.intellij.lang.annotations.Subst");
        }

        public String getLanguageAnnotationClass() {
            return myLanguageAnnotation;
        }

        public String getPatternAnnotationClass() {
            return myPatternAnnotation;
        }

        public String getSubstAnnotationClass() {
            return mySubstAnnotation;
        }

        public void setInstrumentationType(@Nullable String type) {
            if (type != null) {
                setInstrumentationType(InstrumentationType.valueOf(type));
            }
        }

        public void setInstrumentationType(InstrumentationType type) {
            myInstrumentationType = type;
        }

        public void setLanguageAnnotation(@Nullable String languageAnnotation) {
            if (languageAnnotation == null) {
                return;
            }
            myLanguageAnnotation = languageAnnotation;
            myLanguageAnnotationPair = Pair.create(languageAnnotation, Collections.singleton(languageAnnotation));
        }

        public Pair<String, ? extends Set<String>> getLanguageAnnotationPair() {
            return myLanguageAnnotationPair;
        }

        public void setPatternAnnotation(@Nullable String patternAnnotation) {
            if (patternAnnotation == null) {
                return;
            }
            myPatternAnnotation = patternAnnotation;
            myPatternAnnotationPair = Pair.create(patternAnnotation, Collections.singleton(patternAnnotation));
        }

        public Pair<String, ? extends Set<String>> getPatternAnnotationPair() {
            return myPatternAnnotationPair;
        }

        public void setSubstAnnotation(@Nullable String substAnnotation) {
            if (substAnnotation == null) {
                return;
            }
            mySubstAnnotation = substAnnotation;
            mySubstAnnotationPair = Pair.create(substAnnotation, Collections.singleton(substAnnotation));
        }

        public Pair<String, ? extends Set<String>> getSubstAnnotationPair() {
            return mySubstAnnotationPair;
        }

        public boolean isIncludeUncomputablesAsLiterals() {
            return myIncludeUncomputablesAsLiterals;
        }

        public void setIncludeUncomputablesAsLiterals(boolean flag) {
            myIncludeUncomputablesAsLiterals = flag;
        }

        
        public DfaOption getDfaOption() {
            return myDfaOption;
        }

        public void setDfaOption(DfaOption dfaOption) {
            myDfaOption = dfaOption;
        }

        public boolean isSourceModificationAllowed() {
            return mySourceModificationAllowed;
        }

        public void setSourceModificationAllowed(boolean sourceModificationAllowed) {
            mySourceModificationAllowed = sourceModificationAllowed;
        }

        public InstrumentationType getInstrumentation() {
            return myInstrumentationType;
        }

        public void writeState(Element element) {
            JDOMExternalizerUtil.writeField(element, INSTRUMENTATION_TYPE_NAME, myInstrumentationType.toString());
            JDOMExternalizerUtil.writeField(element, LANGUAGE_ANNOTATION_NAME, myLanguageAnnotation);
            JDOMExternalizerUtil.writeField(element, PATTERN_ANNOTATION_NAME, myPatternAnnotation);
            JDOMExternalizerUtil.writeField(element, SUBST_ANNOTATION_NAME, mySubstAnnotation);
            if (myIncludeUncomputablesAsLiterals) {
                JDOMExternalizerUtil.writeField(element, INCLUDE_UNCOMPUTABLES_AS_LITERALS, "true");
            }
            if (mySourceModificationAllowed) {
                JDOMExternalizerUtil.writeField(element, SOURCE_MODIFICATION_ALLOWED, "true");
            }
            switch (myDfaOption) {
                case OFF:
                    break;
                case RESOLVE:
                    JDOMExternalizerUtil.writeField(element, RESOLVE_REFERENCES, Boolean.TRUE.toString());
                    break;
                case ASSIGNMENTS:
                    JDOMExternalizerUtil.writeField(element, LOOK_FOR_VAR_ASSIGNMENTS, Boolean.TRUE.toString());
                    break;
                case DFA:
                    JDOMExternalizerUtil.writeField(element, USE_DFA_IF_AVAILABLE, Boolean.TRUE.toString());
                    break;
            }
        }

        public void loadState(Element element) {
            setInstrumentationType(JDOMExternalizerUtil.readField(element, INSTRUMENTATION_TYPE_NAME));
            setLanguageAnnotation(JDOMExternalizerUtil.readField(element, LANGUAGE_ANNOTATION_NAME));
            setPatternAnnotation(JDOMExternalizerUtil.readField(element, PATTERN_ANNOTATION_NAME));
            setSubstAnnotation(JDOMExternalizerUtil.readField(element, SUBST_ANNOTATION_NAME));
            if (readBoolean(element, RESOLVE_REFERENCES, true)) {
                setDfaOption(DfaOption.RESOLVE);
            }
            if (readBoolean(element, LOOK_FOR_VAR_ASSIGNMENTS, false)) {
                setDfaOption(DfaOption.ASSIGNMENTS);
            }
            if (readBoolean(element, USE_DFA_IF_AVAILABLE, false)) {
                setDfaOption(DfaOption.DFA);
            }
            setIncludeUncomputablesAsLiterals(readBoolean(element, INCLUDE_UNCOMPUTABLES_AS_LITERALS, false));
            setSourceModificationAllowed(readBoolean(element, SOURCE_MODIFICATION_ALLOWED, false));
        }
    }
}
