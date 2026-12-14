// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.daemon;

import consulo.application.Application;
import consulo.application.progress.ProgressManager;
import consulo.application.util.Queryable;
import consulo.application.util.registry.Registry;
import consulo.component.util.Iconable;
import consulo.language.ast.ASTNode;
import consulo.language.impl.ast.LeafElement;
import consulo.language.impl.ast.TreeElement;
import consulo.language.impl.psi.ASTDelegatePsiElement;
import consulo.language.impl.psi.CompositePsiElement;
import consulo.language.impl.psi.PsiElementBase;
import consulo.language.impl.psi.stub.StubBasedPsiElementBase;
import consulo.language.pom.PomTarget;
import consulo.language.psi.BasicInspectionVisitor;
import consulo.language.psi.HintedPsiElementVisitor;
import consulo.language.psi.NavigatablePsiElement;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiElementVisitor;
import consulo.logging.Logger;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationItem;
import consulo.util.dataholder.UserDataHolder;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.util.dataholder.UserDataHolderEx;
import it.unimi.dsi.fastutil.ints.IntArrayList;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class InspectionVisitorOptimizer {
    private static final Logger LOG = Logger.getInstance(InspectionVisitorOptimizer.class);
    private static final boolean useOptimizedVisitors = Registry.is("ide.optimize.inspection.visitors");

    /**
     * Maps each indexed class or interface to the concrete PSI classes accepted for that type.
     * The constructor reads each element's runtime class and adds it to the entries for that class and its supertypes.
     * It skips the excluded types and processes each distinct runtime class once.
     * Each value contains only the distinct runtime classes found in the input list.
     * Visitors use this map to resolve accepted types before selecting element positions.
     * The map and its value lists remain unchanged after construction.
     */
    private final Map<Class<? extends PsiElement>, List<Class<? extends PsiElement>>> myTargetPsiClasses =
        useOptimizedVisitors ? new IdentityHashMap<>(100) : Map.of();

    private final List<? extends PsiElement> myElements;

    /**
     * Groups ascending, zero-based positions in {@link #myElements} by concrete PSI class.
     * The map and position lists remain unchanged after construction.
     *
     * @see #myTargetPsiClasses
     */
    private final Map<Class<? extends PsiElement>, IntArrayList> myElementIndices;
    private static final List<Class<? extends PsiElement>> ALL_ELEMENTS_VISIT_LIST = List.of(PsiElement.class);
    private static final Set<Class<? extends PsiElement>> ALL_ELEMENTS_VISIT_SET = Set.of(PsiElement.class);
    private static final Comparator<ElementCursor> ELEMENT_CURSOR_COMPARATOR = Comparator.comparingInt(c -> c.elementIndex());

    private static final boolean inTests = Application.get().isUnitTestMode();

    /**
     * Indexes the input list. Its contents and order must remain unchanged.
     */
    public InspectionVisitorOptimizer(List<? extends PsiElement> elements) {
        myElements = elements;
        myElementIndices = useOptimizedVisitors ? indexElements() : Map.of();
    }

    @SuppressWarnings("unchecked")
    public static List<? extends Class<? extends PsiElement>> getAcceptingPsiTypes(PsiElementVisitor visitor) {
        if (PsiElementVisitor.EMPTY_VISITOR == visitor) {
            return List.of();
        }
        if (!useOptimizedVisitors) {
            return ALL_ELEMENTS_VISIT_LIST;
        }
        List<? extends Class<? extends PsiElement>> acceptingPsiTypes;
        if (visitor instanceof HintedPsiElementVisitor hinted) {
            acceptingPsiTypes = (List<? extends Class<? extends PsiElement>>) (List) hinted.getHintPsiElements();

            if (inTests) {
                VisitorTypes handlesTypes = VISITOR_TYPES.get(visitor.getClass());
                if (!handlesTypes.overridesVisitPsiElement() && !handlesTypes.handlesElementTypes().equals(acceptingPsiTypes)) {
                    LOG.error("HintedPsiElementVisitor implementations must override PsiElementVisitor.visitElement: " + visitor.getClass().getName());
                }
            }

            if (acceptingPsiTypes.contains(PsiElement.class) || acceptingPsiTypes.isEmpty()) {
                acceptingPsiTypes = ALL_ELEMENTS_VISIT_LIST;
            }
        }
        else {
            acceptingPsiTypes = VISITOR_TYPES.get(visitor.getClass()).handlesElementTypes();
        }

        return acceptingPsiTypes;
    }

    private Map<Class<? extends PsiElement>, IntArrayList> indexElements() {
        List<? extends PsiElement> elements = myElements;
        Map<Class<? extends PsiElement>, IntArrayList> elementIndices = new IdentityHashMap<>();
        for (int i = 0; i < elements.size(); i++) {
            ProgressManager.checkCanceled();
            PsiElement element = elements.get(i);
            Class<? extends PsiElement> elementClass = getElementClass(element);
            IntArrayList indices = elementIndices.computeIfAbsent(elementClass, __ -> new IntArrayList());

            if (indices.isEmpty()) {
                for (Class<? extends PsiElement> aSuper : selfAndSupers(elementClass)) {
                    List<Class<? extends PsiElement>> classes = myTargetPsiClasses.computeIfAbsent(aSuper, __ -> new ArrayList<>());
                    classes.add(elementClass);
                }
            }
            indices.add(i);
        }

        return elementIndices;
    }

    /**
     * Keep the parameter typed as {@code Object} so javac emits {@code invokevirtual Object.getClass}.
     * Calling through {@code PsiElement} emits {@code invokeinterface} and can contend on JVM locks during method resolution.
     */
    @SuppressWarnings("unchecked")
    private static Class<? extends PsiElement> getElementClass(Object element) {
        return (Class<? extends PsiElement>) element.getClass();
    }

    /**
     * Resolves the accepted PSI types to concrete classes from both optimizers in one pass over {@code acceptingPsiTypes}.
     * The result can filter either optimizer's input list.
     * A result containing {@code PsiElement.class} accepts every element.
     */
    public static Set<Class<? extends PsiElement>> getVisitorAcceptClasses(
        List<? extends Class<? extends PsiElement>> acceptingPsiTypes,
        InspectionVisitorOptimizer firstOptimizer,
        InspectionVisitorOptimizer secondOptimizer
    ) {
        return firstOptimizer.getVisitorAcceptClasses(acceptingPsiTypes, secondOptimizer);
    }

    private Set<Class<? extends PsiElement>> getVisitorAcceptClasses(
        List<? extends Class<? extends PsiElement>> acceptingPsiTypes,
        InspectionVisitorOptimizer otherOptimizer
    ) {
        if (acceptingPsiTypes == ALL_ELEMENTS_VISIT_LIST) {
            return ALL_ELEMENTS_VISIT_SET;
        }
        Map<Class<? extends PsiElement>, List<Class<? extends PsiElement>>> targetPsiClasses = myTargetPsiClasses;
        if (acceptingPsiTypes.size() == 1 && otherOptimizer == null) {
            return Set.copyOf(targetPsiClasses.getOrDefault(acceptingPsiTypes.get(0), Collections.emptyList()));
        }

        Set<Class<? extends PsiElement>> accepts = null;
        for (Class<? extends PsiElement> psiType : acceptingPsiTypes) {
            List<Class<? extends PsiElement>> classes = targetPsiClasses.getOrDefault(psiType, Collections.emptyList());
            List<Class<? extends PsiElement>> otherClasses = otherOptimizer == null
                ? Collections.emptyList()
                : otherOptimizer.myTargetPsiClasses.getOrDefault(psiType, Collections.emptyList());
            if (!classes.isEmpty() || !otherClasses.isEmpty()) {
                if (accepts == null) {
                    accepts = new HashSet<>();
                }
                accepts.addAll(classes);
                accepts.addAll(otherClasses);
            }
        }

        return accepts == null ? Set.of() : accepts;
    }

    public static void clearCache() {
        SELF_AND_SUPERS.clear();
    }

    private static final Map<Class<?>, Class<? extends PsiElement>[]> SELF_AND_SUPERS = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    private static Class<? extends PsiElement>[] selfAndSupers(Class<?> clazz) {
        return SELF_AND_SUPERS.computeIfAbsent(clazz, aClazz -> {
            if (isExcluded(aClazz)) {
                return new Class[0];
            }
            Set<Class<?>> supers = new LinkedHashSet<>();
            List<Class<?>> queue = new ArrayList<>();
            supers.add(aClazz);
            queue.add(aClazz);
            for (int i = 0; i < queue.size(); i++) {
                Class<?> aClass = queue.get(i);
                for (Class<?> anInterface : aClass.getInterfaces()) {
                    if (!isExcluded(anInterface) && supers.add(anInterface)) {
                        queue.add(anInterface);
                    }
                }
                Class<?> superClass = aClass.getSuperclass();
                if (superClass != null && superClass != Object.class && !isExcluded(superClass) && supers.add(superClass)) {
                    queue.add(superClass);
                }
            }
            return supers.toArray(new Class[0]);
        });
    }

    private static boolean isExcluded(Class<?> clazz) {
        return excludedClasses.contains(clazz);
    }

    private static final Set<Class<?>> excludedClasses = Set.of(
        ASTDelegatePsiElement.class,
        ASTNode.class,
        AtomicReference.class,
        Cloneable.class,
        CompositePsiElement.class,
        Iconable.class,
        LeafElement.class,
        Navigatable.class,
        NavigationItem.class,
        NavigatablePsiElement.class,
        PomTarget.class,
        PsiElementBase.class,
        Queryable.class,
        Serializable.class,
        StubBasedPsiElementBase.class,
        TreeElement.class,
        UserDataHolder.class,
        UserDataHolderBase.class,
        UserDataHolderEx.class
    );

    public void acceptElements(PsiElementVisitor elementVisitor) {
        List<? extends Class<? extends PsiElement>> acceptingPsiTypes = getAcceptingPsiTypes(elementVisitor);
        acceptElements(filterElements(acceptingPsiTypes), element -> element.accept(elementVisitor));
    }

    /**
     * Resolves {@code acceptingPsiTypes} to concrete PSI classes, then selects the elements whose runtime classes belong to that set.
     * The result preserves the input order and may reuse the input list when no filtering is needed.
     */
    public List<? extends PsiElement> filterElements(List<? extends Class<? extends PsiElement>> acceptingPsiTypes) {
        return filterElements(getVisitorAcceptClasses(acceptingPsiTypes, null));
    }

    /**
     * Selects elements by their concrete classes and preserves the input order.
     * The set can include classes found only in other optimizers.
     * A set containing {@code PsiElement.class} accepts every element.
     * Uses the stored positions without further {@code getClass()} calls.
     * Copies one matching bucket directly and merges multiple buckets with a priority queue.
     */
    public List<? extends PsiElement> filterElements(Set<? extends Class<? extends PsiElement>> acceptingPsiClasses) {
        List<? extends PsiElement> elements = myElements;
        if (acceptingPsiClasses.contains(PsiElement.class)) {
            return elements;
        }
        if (acceptingPsiClasses.isEmpty() || elements.isEmpty()) {
            return List.of();
        }
        IntArrayList firstIndices = null;
        PriorityQueue<ElementCursor> cursors = null;
        int size = 0;
        for (Class<? extends PsiElement> acceptingClass : acceptingPsiClasses) {
            ProgressManager.checkCanceled();
            IntArrayList indices = myElementIndices.get(acceptingClass);
            if (indices != null) {
                if (firstIndices == null) {
                    firstIndices = indices;
                }
                else {
                    if (cursors == null) {
                        cursors = new PriorityQueue<>(ELEMENT_CURSOR_COMPARATOR);
                        cursors.add(new ElementCursor(firstIndices));
                    }
                    cursors.add(new ElementCursor(indices));
                }
                size += indices.size();
            }
        }
        if (firstIndices == null) {
            return List.of();
        }
        if (size == elements.size()) {
            return elements;
        }
        List<PsiElement> result = new ArrayList<>(size);
        if (cursors == null) {
            for (int i = 0; i < firstIndices.size(); i++) {
                ProgressManager.checkCanceled();
                result.add(elements.get(firstIndices.getInt(i)));
            }
        }
        else {
            while (!cursors.isEmpty()) {
                ProgressManager.checkCanceled();
                ElementCursor cursor = cursors.remove();
                result.add(elements.get(cursor.elementIndex()));
                if (++cursor.myOffset < cursor.myIndices.size()) {
                    cursors.add(cursor);
                }
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Visits every supplied element in list order.
     */
    public static void acceptElements(List<? extends PsiElement> elements, Consumer<? super PsiElement> consumer) {
        //noinspection ForLoopReplaceableByForEach
        for (int i = 0; i < elements.size(); i++) {
            ProgressManager.checkCanceled();
            consumer.accept(elements.get(i));
        }
    }

    private static final class ElementCursor {
        private final IntArrayList myIndices;
        private int myOffset;

        private ElementCursor(IntArrayList indices) {
            myIndices = indices;
        }

        private int elementIndex() {
            return myIndices.getInt(myOffset);
        }
    }

    private record VisitorTypes(List<? extends Class<? extends PsiElement>> handlesElementTypes, boolean overridesVisitPsiElement) {
    }

    private static Collection<String> getVisitorClasses() {
        Set<String> result = new HashSet<>();
        Application.get().getExtensionPoint(BasicInspectionVisitor.class)
            .forEach(visitor -> result.add(visitor.getVisitorClass().getName()));
        return result;
    }

    private static final ClassValue<VisitorTypes> VISITOR_TYPES = new ClassValue<>() {
        @Override
        @SuppressWarnings("unchecked")
        protected VisitorTypes computeValue(Class<?> type) {
            List<Class<PsiElement>> visitClasses = new ArrayList<>();

            Collection<String> visitorClasses = getVisitorClasses();

            Class<?> superClass = type;
            breakWhile:
            while (superClass != null) {
                if (superClass == PsiElementVisitor.class) {
                    // no basic visitor defined in hierarchy
                    return new VisitorTypes(ALL_ELEMENTS_VISIT_LIST, visitClasses.contains(PsiElement.class));
                }

                if (visitorClasses.contains(superClass.getName())) {
                    break;
                }

                for (Method declaredMethod : superClass.getDeclaredMethods()) {
                    if (declaredMethod.getParameterCount() == 1
                        && declaredMethod.getName().startsWith("visit")
                        && Modifier.isPublic(declaredMethod.getModifiers())
                        && !Modifier.isAbstract(declaredMethod.getModifiers())
                        && !Modifier.isStatic(declaredMethod.getModifiers())) {
                        Class<PsiElement> parameterType = (Class<PsiElement>) declaredMethod.getParameterTypes()[0];
                        visitClasses.add(parameterType);
                        if (parameterType == PsiElement.class) {
                            break breakWhile;
                        }
                    }
                }

                if (HintedPsiElementVisitor.class.isAssignableFrom(superClass)) {
                    // do not inspect parent
                    break;
                }

                superClass = superClass.getSuperclass();
            }

            if (visitClasses.contains(PsiElement.class)) {
                return new VisitorTypes(ALL_ELEMENTS_VISIT_LIST, true);
            }

            return new VisitorTypes(List.copyOf(visitClasses), false);
        }
    };
}
