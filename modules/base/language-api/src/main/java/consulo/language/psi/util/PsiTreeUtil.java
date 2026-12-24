/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.language.psi.util;

import com.uber.nullaway.annotations.Contract;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.CachedValueProvider;
import consulo.document.util.TextRange;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.file.FileViewProvider;
import consulo.language.psi.*;
import consulo.language.psi.resolve.PsiElementProcessor;
import consulo.language.psi.resolve.PsiScopeProcessor;
import consulo.language.psi.resolve.ResolveState;
import consulo.language.psi.stub.StubElement;
import consulo.language.version.LanguageVersion;
import consulo.language.version.LanguageVersionResolver;
import consulo.logging.Logger;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.dataholder.Key;
import consulo.util.lang.ObjectUtil;
import consulo.util.lang.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class PsiTreeUtil {
    private static final Logger LOG = Logger.getInstance(PsiTreeUtil.class);

    private static final Key<Integer> INDEX = Key.create("PsiTreeUtil.copyElements.INDEX");
    private static final Key<Object> MARKER = Key.create("PsiTreeUtil.copyElements.MARKER");

    @SuppressWarnings("unchecked")
    private static final Class<? extends PsiElement>[] WS = new Class[]{PsiWhiteSpace.class};
    @SuppressWarnings("unchecked")
    private static final Class<? extends PsiElement>[] WS_COMMENTS = new Class[]{PsiWhiteSpace.class, PsiComment.class};

    /**
     * Checks whether one element in the psi tree is under another.
     *
     * @param ancestor parent candidate. <code>false</code> will be returned if ancestor is null.
     * @param element  child candidate
     * @param strict   whether return true if ancestor and parent are the same.
     * @return true if element has ancestor as its parent somewhere in the hierarchy and false otherwise.
     */
    @Contract("null, _, _ -> false")
    public static boolean isAncestor(@Nullable PsiElement ancestor, PsiElement element, boolean strict) {
        if (ancestor == null) {
            return false;
        }
        // fast path to avoid loading tree
        if (ancestor instanceof StubBasedPsiElement ancestorStub && ancestorStub.getStub() != null
            || element instanceof StubBasedPsiElement elementStub && elementStub.getStub() != null) {
            if (ancestor.getContainingFile() != element.getContainingFile()) {
                return false;
            }
        }

        boolean stopAtFileLevel = !(ancestor instanceof PsiFile || ancestor instanceof PsiDirectory);

        PsiElement parent = strict ? element.getParent() : element;
        while (true) {
            if (parent == null) {
                return false;
            }
            if (parent.equals(ancestor)) {
                return true;
            }
            if (stopAtFileLevel && parent instanceof PsiFile) {
                return false;
            }
            parent = parent.getParent();
        }
    }

    /**
     * Checks whether one element in the psi tree is under another in {@link PsiElement#getContext()}  hierarchy.
     *
     * @param ancestor parent candidate. <code>false</code> will be returned if ancestor is null.
     * @param element  child candidate
     * @param strict   whether return true if ancestor and parent are the same.
     * @return true if element has ancestor as its parent somewhere in the hierarchy and false otherwise.
     */
    @Contract("null, _, _ -> false")
    public static boolean isContextAncestor(@Nullable PsiElement ancestor, PsiElement element, boolean strict) {
        if (ancestor == null) {
            return false;
        }
        boolean stopAtFileLevel = !(ancestor instanceof PsiFile || ancestor instanceof PsiDirectory);
        PsiElement parent = strict ? element.getContext() : element;
        while (true) {
            if (parent == null) {
                return false;
            }
            if (parent.equals(ancestor)) {
                return true;
            }
            if (stopAtFileLevel && parent instanceof PsiFile) {
                PsiElement context = parent.getContext();
                if (context == null) {
                    return false;
                }
            }
            parent = parent.getContext();
        }
    }

    public static @Nullable PsiElement findCommonParent(List<? extends PsiElement> elements) {
        if (elements.isEmpty()) {
            return null;
        }
        PsiElement toReturn = null;
        for (PsiElement element : elements) {
            if (element == null) {
                continue;
            }
            toReturn = toReturn == null ? element : findCommonParent(toReturn, element);
            if (toReturn == null) {
                return null;
            }
        }

        return toReturn;
    }

    public static @Nullable PsiElement findCommonParent(PsiElement... elements) {
        if (elements.length == 0) {
            return null;
        }
        PsiElement toReturn = null;
        for (PsiElement element : elements) {
            if (element == null) {
                continue;
            }
            toReturn = toReturn == null ? element : findCommonParent(toReturn, element);
            if (toReturn == null) {
                return null;
            }
        }

        return toReturn;
    }

    public static @Nullable PsiElement findCommonParent(PsiElement element1, PsiElement element2) {
        // optimization
        if (element1 == element2) {
            return element1;
        }
        PsiFile containingFile = element1.getContainingFile();
        PsiElement topLevel = containingFile == element2.getContainingFile() ? containingFile : null;

        ArrayList<PsiElement> parents1 = getParents(element1, topLevel);
        ArrayList<PsiElement> parents2 = getParents(element2, topLevel);
        int size = Math.min(parents1.size(), parents2.size());
        PsiElement parent = topLevel;
        for (int i = 1; i <= size; i++) {
            PsiElement parent1 = parents1.get(parents1.size() - i);
            PsiElement parent2 = parents2.get(parents2.size() - i);
            if (!parent1.equals(parent2)) {
                break;
            }
            parent = parent1;
        }
        return parent;
    }


    private static ArrayList<PsiElement> getParents(PsiElement element, @Nullable PsiElement topLevel) {
        ArrayList<PsiElement> parents = new ArrayList<>();
        PsiElement parent = element;
        while (parent != topLevel && parent != null) {
            parents.add(parent);
            parent = parent.getParent();
        }
        return parents;
    }

    public static @Nullable PsiElement findCommonContext(PsiElement... elements) {
        return findCommonContext(Arrays.asList(elements));
    }

    public static @Nullable PsiElement findCommonContext(Collection<? extends PsiElement> elements) {
        if (elements.isEmpty()) {
            return null;
        }
        PsiElement toReturn = null;
        for (PsiElement element : elements) {
            if (element == null) {
                continue;
            }
            toReturn = toReturn == null ? element : findCommonContext(toReturn, element);
            if (toReturn == null) {
                return null;
            }
        }
        return toReturn;
    }

    public static @Nullable PsiElement findCommonContext(PsiElement element1, PsiElement element2) {
        // optimization
        if (element1 == element2) {
            return element1;
        }
        PsiFile containingFile = element1.getContainingFile();
        PsiElement topLevel = containingFile == element2.getContainingFile() ? containingFile : null;

        ArrayList<PsiElement> parents1 = getContexts(element1, topLevel);
        ArrayList<PsiElement> parents2 = getContexts(element2, topLevel);
        int size = Math.min(parents1.size(), parents2.size());
        PsiElement parent = topLevel;
        for (int i = 1; i <= size; i++) {
            PsiElement parent1 = parents1.get(parents1.size() - i);
            PsiElement parent2 = parents2.get(parents2.size() - i);
            if (!parent1.equals(parent2)) {
                break;
            }
            parent = parent1;
        }
        return parent;
    }


    private static ArrayList<PsiElement> getContexts(PsiElement element, @Nullable PsiElement topLevel) {
        ArrayList<PsiElement> parents = new ArrayList<>();
        PsiElement parent = element;
        while (parent != topLevel && parent != null) {
            parents.add(parent);
            parent = parent.getContext();
        }
        return parents;
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T findChildOfType(@Nullable PsiElement element, Class<T> aClass) {
        return findChildOfAnyType(element, true, aClass);
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T findChildOfType(
        @Nullable PsiElement element,
        Class<T> aClass,
        boolean strict
    ) {
        return findChildOfAnyType(element, strict, aClass);
    }

    /**
     * Recursive (depth first) strict({@code element} isn't included) search for first element of any of given {@code classes}.
     *
     * @param element a PSI element to start search from.
     * @param classes element types to search for.
     * @param <T>     type to cast found element to.
     * @return first found element, or null if nothing found.
     */
    @Contract("null, _ -> null")
    @RequiredReadAction
    @SafeVarargs
    public static <T extends PsiElement> @Nullable T findChildOfAnyType(
        @Nullable PsiElement element,
        Class<? extends T>... classes
    ) {
        return findChildOfAnyType(element, true, classes);
    }

    /**
     * Recursive (depth first) search for first element of any of given {@code classes}.
     *
     * @param element a PSI element to start search from.
     * @param strict  if false the {@code element} is also included in the search.
     * @param classes element types to search for.
     * @param <T>     type to cast found element to.
     * @return first found element, or null if nothing found.
     */
    @Contract("null, _, _ -> null")
    @RequiredReadAction
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T findChildOfAnyType(
        final @Nullable PsiElement element,
        final boolean strict,
        final Class<? extends T>... classes
    ) {
        PsiElementProcessor.FindElement<PsiElement> processor = new PsiElementProcessor.FindElement<>() {
            @Override
            public boolean execute(PsiElement each) {
                return strict && each == element || !instanceOf(each, classes) || setFound(each);
            }
        };

        processElements(element, processor);
        return (T) processor.getFoundElement();
    }


    @RequiredReadAction
    public static <T extends PsiElement> Collection<T> findChildrenOfType(
        @Nullable PsiElement element,
        Class<? extends T> aClass
    ) {
        return findChildrenOfAnyType(element, aClass);
    }

    /**
     * Recursive (depth-first) search for all descendant elements that are an instance of any of {@code classes}.
     *
     * @param element a PSI element to start search from. It is not included in the search.
     * @param classes element types to search for.
     * @param <T>     type to cast found elements to.
     * @return {@code Collection<T>} of all found elements, or empty {@code List<T>} if nothing found.
     * @see #findChildrenOfAnyType(PsiElement, boolean, Class[])
     */
    @SafeVarargs
    public static <T extends PsiElement> Collection<T> findChildrenOfAnyType(@Nullable PsiElement element,
                                                                             Class<? extends T>... classes) {
        return findChildrenOfAnyType(element, true, classes);
    }

    /**
     * Recursive (depth-first) search for all descendant elements that are an instance of any of {@code classes}.
     *
     * @param element a PSI element to start search from.
     * @param strict  if {@code true} then the {@code element} itself is not included in the search.
     * @param classes element types to search for.
     * @param <T>     type to cast found elements to.
     * @return {@code Collection<T>} of all found elements, or empty {@code List<T>} if nothing found.
     */
    @SafeVarargs
    public static <T extends PsiElement> Collection<T> findChildrenOfAnyType(@Nullable PsiElement element,
                                                                             boolean strict,
                                                                             Class<? extends T>... classes) {
        if (element == null) {
            return Collections.emptyList();
        }

        PsiElementProcessor.CollectElements<PsiElement> processor = new PsiElementProcessor.CollectElements<PsiElement>() {
            @Override
            public boolean execute(PsiElement each) {
                if (strict && each == element) {
                    return true;
                }
                if (instanceOf(each, classes)) {
                    return super.execute(each);
                }
                return true;
            }
        };
        processElements(element, processor);
        //noinspection unchecked
        return (Collection<T>) processor.getCollection();
    }

    /**
     * Non-recursive search for element of type T amongst given {@code element} children.
     *
     * @param element a PSI element to start search from.
     * @param aClass  element type to search for.
     * @param <T>     element type to search for.
     * @return first found element, or null if nothing found.
     */
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getChildOfType(@Nullable PsiElement element, Class<T> aClass) {
        if (element == null) {
            return null;
        }
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (aClass.isInstance(child)) {
                return (T) child;
            }
        }
        return null;
    }

    public static @Nullable PsiElement findFirstParent(@Nullable PsiElement element, Predicate<PsiElement> condition) {
        return findFirstParent(element, false, condition);
    }

    public static @Nullable PsiElement findFirstParent(@Nullable PsiElement element, boolean strict, Predicate<PsiElement> condition) {
        if (strict && element != null) {
            element = element.getParent();
        }

        while (element != null) {
            if (condition.test(element)) {
                return element;
            }
            element = element.getParent();
        }
        return null;
    }


    @RequiredReadAction
    public static <T extends PsiElement> T getRequiredChildOfType(PsiElement element, Class<T> aClass) {
        T child = getChildOfType(element, aClass);
        assert child != null : "Missing required child of type " + aClass.getName();
        return child;
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> T @Nullable [] getChildrenOfType(@Nullable PsiElement element, Class<T> aClass) {
        if (element == null) {
            return null;
        }

        List<T> result = null;
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (aClass.isInstance(child)) {
                if (result == null) {
                    result = new ArrayList<>();
                }
                result.add((T) child);
            }
        }
        return result == null ? null : ArrayUtil.toObjectArray(result, aClass);
    }

    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> List<T> getChildrenOfTypeAsList(@Nullable PsiElement element, Class<T> aClass) {
        if (element == null) {
            return Collections.emptyList();
        }

        List<T> result = new ArrayList<>();
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (aClass.isInstance(child)) {
                result.add((T) child);
            }
        }
        return result;
    }

    /**
     * The siblings from {@code start} to {@code end}, both included.
     *
     * @throws IllegalArgumentException when {@code end} is not {@code start} or one of its next siblings
     */
    @RequiredReadAction
    public static List<PsiElement> getElementsOfRange(PsiElement start, PsiElement end) {
        List<PsiElement> result = new ArrayList<>();
        for (PsiElement e = start; e != end; e = e.getNextSibling()) {
            if (e == null) {
                throw new IllegalArgumentException("Invalid range: " + start + ".." + end);
            }
            result.add(e);
        }
        result.add(end);
        return result;
    }

    @RequiredReadAction
    public static <T extends PsiElement> @Nullable T getStubChildOfType(@Nullable PsiElement element, Class<T> aClass) {
        if (element == null) {
            return null;
        }
        StubElement<?> stub = element instanceof StubBasedPsiElement ? ((StubBasedPsiElement<?>) element).getStub() : null;
        if (stub == null) {
            return getChildOfType(element, aClass);
        }
        for (StubElement<?> childStub : stub.getChildrenStubs()) {
            PsiElement child = childStub.getPsi();
            if (aClass.isInstance(child)) {
                return aClass.cast(child);
            }
        }
        return null;
    }

    @RequiredReadAction
    public static <T extends PsiElement> List<T> getStubChildrenOfTypeAsList(@Nullable PsiElement element, Class<T> aClass) {
        if (element == null) {
            return Collections.emptyList();
        }
        StubElement<?> stub = element instanceof StubBasedPsiElement elementStub ? elementStub.getStub() : null;
        if (stub == null) {
            return getChildrenOfTypeAsList(element, aClass);
        }

        List<T> result = new ArrayList<>();
        for (StubElement childStub : stub.getChildrenStubs()) {
            PsiElement child = childStub.getPsi();
            if (aClass.isInstance(child)) {
                result.add(aClass.cast(child));
            }
        }
        return result;
    }

    public static boolean instanceOf(Object object, Class<?>... classes) {
        if (classes != null) {
            for (Class<?> c : classes) {
                if (c.isInstance(object)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns a direct child of the specified element which has any of the specified classes.
     *
     * @param element the element to get the child for.
     * @param classes the array of classes.
     * @return the element, or null if none was found.
     * @since 5.1
     */
    @Contract("null, _ -> null")
    @RequiredReadAction
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getChildOfAnyType(@Nullable PsiElement element, Class<? extends T>... classes) {
        if (element == null) {
            return null;
        }
        for (PsiElement child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            for (Class<? extends T> aClass : classes) {
                if (aClass.isInstance(child)) {
                    return (T) child;
                }
            }
        }
        return null;
    }

    @Contract("null, _ -> null")
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getNextSiblingOfType(@Nullable PsiElement sibling, Class<T> aClass) {
        if (sibling == null) {
            return null;
        }
        for (PsiElement child = sibling.getNextSibling(); child != null; child = child.getNextSibling()) {
            if (aClass.isInstance(child)) {
                return (T) child;
            }
        }
        return null;
    }

    @Contract("null, _ -> null")
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getPrevSiblingOfType(@Nullable PsiElement sibling, Class<T> aClass) {
        if (sibling == null) {
            return null;
        }
        for (PsiElement child = sibling.getPrevSibling(); child != null; child = child.getPrevSibling()) {
            if (aClass.isInstance(child)) {
                return (T) child;
            }
        }
        return null;
    }

    @Contract("null, _ -> null")
    public static <T extends PsiElement> @Nullable T getTopmostParentOfType(@Nullable PsiElement element, Class<T> aClass) {
        T answer = getParentOfType(element, aClass);

        do {
            T next = getParentOfType(answer, aClass);
            if (next == null) {
                break;
            }
            answer = next;
        }
        while (true);

        return answer;
    }

    @Contract("null, _ -> null")
    public static <T extends PsiElement> @Nullable T getParentOfType(@Nullable PsiElement element, Class<T> aClass) {
        return getParentOfType(element, aClass, true);
    }

    @Contract("null -> null")
    @SuppressWarnings("unchecked")
    public static @Nullable PsiElement getStubOrPsiParent(@Nullable PsiElement element) {
        if (element instanceof StubBasedPsiElement elementStub) {
            StubElement stub = elementStub.getStub();
            if (stub != null) {
                StubElement parentStub = stub.getParentStub();
                return parentStub != null ? parentStub.getPsi() : null;
            }
        }
        return element != null ? element.getParent() : null;
    }

    @Contract("null, _ -> null")
    @SuppressWarnings("unchecked")
    public static <E extends PsiElement> @Nullable E getStubOrPsiParentOfType(@Nullable PsiElement element, Class<E> parentClass) {
        if (element instanceof StubBasedPsiElement elementStub) {
            StubElement stub = elementStub.getStub();
            if (stub != null) {
                return (E) stub.getParentStubOfType(parentClass);
            }
        }
        return getParentOfType(element, parentClass);
    }

    @Contract("null, _, _, _ -> null")
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getContextOfType(
        @Nullable PsiElement element,
        Class<T> aClass,
        boolean strict,
        Class<? extends PsiElement>... stopAt
    ) {
        if (element == null) {
            return null;
        }
        if (strict) {
            element = element.getContext();
        }

        while (element != null && !aClass.isInstance(element)) {
            if (instanceOf(element, stopAt)) {
                return null;
            }
            element = element.getContext();
        }

        return (T) element;
    }

    @Contract("null, _, _ -> null")
    public static <T extends PsiElement> @Nullable T getContextOfType(
        @Nullable PsiElement element,
        Class<? extends T> aClass,
        boolean strict
    ) {
        return getContextOfType(element, strict, aClass);
    }

    @SafeVarargs
    public static <T extends PsiElement> @Nullable T getContextOfType(@Nullable PsiElement element, Class<? extends T>... classes) {
        return getContextOfType(element, true, classes);
    }

    @Contract("null, _, _ -> null")
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getContextOfType(
        @Nullable PsiElement element,
        boolean strict,
        Class<? extends T>... classes
    ) {
        if (element == null) {
            return null;
        }
        if (strict) {
            element = element.getContext();
        }

        while (element != null && !instanceOf(element, classes)) {
            element = element.getContext();
        }

        return (T) element;
    }

    @Contract("null, _, _ -> null")
    public static <T extends PsiElement> @Nullable T getParentOfType(@Nullable PsiElement element, Class<T> aClass, boolean strict) {
        return getParentOfType(element, aClass, strict, -1);
    }

    @Contract("null, _, _, _ -> null")
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getParentOfType(
        @Nullable PsiElement element,
        Class<T> aClass,
        boolean strict,
        int minStartOffset
    ) {
        if (element == null) {
            return null;
        }

        if (strict) {
            if (element instanceof PsiFile) {
                return null;
            }
            element = element.getParent();
        }

        while (element != null && (minStartOffset == -1 || element.getNode().getStartOffset() >= minStartOffset)) {
            if (aClass.isInstance(element)) {
                return (T) element;
            }
            if (element instanceof PsiFile) {
                return null;
            }
            element = element.getParent();
        }

        return null;
    }

    @Contract("null, _, _, _ -> null")
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getParentOfType(
        @Nullable PsiElement element,
        Class<T> aClass,
        boolean strict,
        Class<? extends PsiElement>... stopAt
    ) {
        if (element == null) {
            return null;
        }
        if (strict) {
            if (element instanceof PsiFile) {
                return null;
            }
            element = element.getParent();
        }

        while (element != null && !aClass.isInstance(element)) {
            if (instanceOf(element, stopAt) || element instanceof PsiFile) {
                return null;
            }
            element = element.getParent();
        }

        return (T) element;
    }


    public static <T extends PsiElement> List<T> collectParents(
        PsiElement element,
        Class<? extends T> parent,
        boolean includeMyself,
        Predicate<? super PsiElement> stopCondition
    ) {
        if (!includeMyself) {
            element = element.getParent();
        }
        List<T> parents = new ArrayList<>();
        while (element != null) {
            if (stopCondition.test(element)) {
                break;
            }
            if (parent.isInstance(element)) {
                parents.add(parent.cast(element));
            }
            element = element.getParent();
        }
        return parents;
    }

    @Contract("null, _ -> null")
    public static @Nullable PsiElement skipParentsOfType(@Nullable PsiElement element, Class... parentClasses) {
        if (element == null) {
            return null;
        }
        for (PsiElement e = element.getParent(); e != null; e = e.getParent()) {
            if (!instanceOf(e, parentClasses)) {
                return e;
            }
        }
        return null;
    }

    @Contract("null, _ -> null")
    @SafeVarargs
    public static <T extends PsiElement> @Nullable T getParentOfType(
        @Nullable PsiElement element,
        Class<? extends T>... classes
    ) {
        if (element == null || element instanceof PsiFile) {
            return null;
        }
        PsiElement parent = element.getParent();
        if (parent == null) {
            return null;
        }
        return getNonStrictParentOfType(parent, classes);
    }

    @Contract("null, _ -> null")
    @SafeVarargs
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T getNonStrictParentOfType(
        @Nullable PsiElement element,
        Class<? extends T>... classes
    ) {
        PsiElement run = element;
        while (run != null) {
            if (instanceOf(run, classes)) {
                return (T) run;
            }
            if (run instanceof PsiFile) {
                break;
            }
            run = run.getParent();
        }

        return null;
    }


    @RequiredReadAction
    public static PsiElement[] collectElements(@Nullable PsiElement element, PsiElementFilter filter) {
        PsiElementProcessor.CollectFilteredElements<PsiElement> processor =
            new PsiElementProcessor.CollectFilteredElements<>(filter);
        processElements(element, processor);
        return processor.toArray();
    }

    @RequiredReadAction
    @SafeVarargs
    public static <T extends PsiElement> Collection<T> collectElementsOfType(@Nullable PsiElement element, Class<T>... classes) {
        return findChildrenOfAnyType(element, false, classes);
    }

    public static void mark(PsiElement element, Object marker) {
        element.putCopyableUserData(MARKER, marker);
    }

    @RequiredReadAction
    public static @Nullable PsiElement releaseMark(PsiElement root, Object marker) {
        if (marker.equals(root.getCopyableUserData(MARKER))) {
            root.putCopyableUserData(MARKER, null);
            return root;
        }
        else {
            PsiElement child = root.getFirstChild();
            while (child != null) {
                PsiElement result = releaseMark(child, marker);
                if (result != null) {
                    return result;
                }
                child = child.getNextSibling();
            }
            return null;
        }
    }

    @RequiredReadAction
    public static <T extends PsiElement> @Nullable T findElementOfClassAtOffset(
        PsiFile file,
        int offset,
        Class<T> clazz,
        boolean strictStart
    ) {
        List<PsiFile> psiRoots = file.getViewProvider().getAllFiles();
        T result = null;
        for (PsiElement root : psiRoots) {
            PsiElement elementAt = root.findElementAt(offset);
            if (elementAt != null) {
                T parent = getParentOfType(elementAt, clazz, strictStart);
                if (parent != null) {
                    TextRange range = parent.getTextRange();
                    if (!strictStart || range.getStartOffset() == offset) {
                        if (result == null || result.getTextRange().getEndOffset() > range.getEndOffset()) {
                            result = parent;
                        }
                    }
                }
            }
        }

        return result;
    }

    @RequiredReadAction
    @SafeVarargs
    public static <T extends PsiElement> @Nullable T findElementOfClassAtOffsetWithStopSet(
        PsiFile file,
        int offset,
        Class<T> clazz,
        boolean strictStart,
        Class<? extends PsiElement>... stopAt
    ) {
        List<PsiFile> psiRoots = file.getViewProvider().getAllFiles();
        T result = null;
        for (PsiElement root : psiRoots) {
            PsiElement elementAt = root.findElementAt(offset);
            if (elementAt != null) {
                T parent = getParentOfType(elementAt, clazz, strictStart, stopAt);
                if (parent != null) {
                    TextRange range = parent.getTextRange();
                    if (!strictStart || range.getStartOffset() == offset) {
                        if (result == null || result.getTextRange().getEndOffset() > range.getEndOffset()) {
                            result = parent;
                        }
                    }
                }
            }
        }

        return result;
    }

    /**
     * @return maximal element of specified Class starting at startOffset exactly and ending not farther than endOffset
     */
    @RequiredReadAction
    public static <T extends PsiElement> @Nullable T findElementOfClassAtRange(
        PsiFile file,
        int startOffset,
        int endOffset,
        Class<T> clazz
    ) {
        FileViewProvider viewProvider = file.getViewProvider();
        T result = null;
        for (Language lang : viewProvider.getLanguages()) {
            PsiElement elementAt = viewProvider.findElementAt(startOffset, lang);
            T run = getParentOfType(elementAt, clazz, false);
            T prev = run;
            while (run != null && run.getTextRange().getStartOffset() == startOffset && run.getTextRange().getEndOffset() <= endOffset) {
                prev = run;
                run = getParentOfType(run, clazz);
            }

            if (prev == null) {
                continue;
            }
            int elementStartOffset = prev.getTextRange().getStartOffset();
            int elementEndOffset = prev.getTextRange().getEndOffset();
            if (elementStartOffset != startOffset || elementEndOffset > endOffset) {
                continue;
            }

            if (result == null || result.getTextRange().getEndOffset() < elementEndOffset) {
                result = prev;
            }
        }

        return result;
    }


    @RequiredReadAction
    public static PsiElement getDeepestFirst(PsiElement elt) {
        PsiElement res = elt;
        do {
            PsiElement firstChild = res.getFirstChild();
            if (firstChild == null) {
                return res;
            }
            res = firstChild;
        }
        while (true);
    }


    @RequiredReadAction
    public static PsiElement getDeepestLast(PsiElement elt) {
        PsiElement res = elt;
        do {
            PsiElement lastChild = res.getLastChild();
            if (lastChild == null) {
                return res;
            }
            res = lastChild;
        }
        while (true);
    }

    @RequiredReadAction
    public static @Nullable PsiElement prevLeaf(PsiElement current) {
        PsiElement prevSibling = current.getPrevSibling();
        if (prevSibling != null) {
            return lastChild(prevSibling);
        }
        PsiElement parent = current.getParent();
        if (parent == null || parent instanceof PsiFile) {
            return null;
        }
        return prevLeaf(parent);
    }

    @RequiredReadAction
    public static @Nullable PsiElement nextLeaf(PsiElement current) {
        PsiElement nextSibling = current.getNextSibling();
        if (nextSibling != null) {
            return firstChild(nextSibling);
        }
        PsiElement parent = current.getParent();
        if (parent == null || parent instanceof PsiFile) {
            return null;
        }
        return nextLeaf(parent);
    }

    @RequiredReadAction
    public static PsiElement lastChild(PsiElement element) {
        PsiElement lastChild = element.getLastChild();
        if (lastChild != null) {
            return lastChild(lastChild);
        }
        return element;
    }

    @RequiredReadAction
    public static PsiElement firstChild(PsiElement element) {
        PsiElement child = element.getFirstChild();
        if (child != null) {
            return firstChild(child);
        }
        return element;
    }

    @RequiredReadAction
    public static @Nullable PsiElement prevLeaf(PsiElement element, boolean skipEmptyElements) {
        PsiElement prevLeaf = prevLeaf(element);
        while (skipEmptyElements && prevLeaf != null && prevLeaf.getTextLength() == 0) prevLeaf = prevLeaf(prevLeaf);
        return prevLeaf;
    }

    @RequiredReadAction
    public static @Nullable PsiElement prevVisibleLeaf(PsiElement element) {
        PsiElement prevLeaf = prevLeaf(element, true);
        while (prevLeaf != null && StringUtil.isEmptyOrSpaces(prevLeaf.getText())) prevLeaf = prevLeaf(prevLeaf, true);
        return prevLeaf;
    }

    @RequiredReadAction
    public static @Nullable PsiElement nextVisibleLeaf(PsiElement element) {
        PsiElement nextLeaf = nextLeaf(element, true);
        while (nextLeaf != null && StringUtil.isEmptyOrSpaces(nextLeaf.getText())) nextLeaf = nextLeaf(nextLeaf, true);
        return nextLeaf;
    }

    @RequiredReadAction
    public static @Nullable PsiElement nextLeaf(PsiElement element, boolean skipEmptyElements) {
        PsiElement nextLeaf = nextLeaf(element);
        while (skipEmptyElements && nextLeaf != null && nextLeaf.getTextLength() == 0) nextLeaf = nextLeaf(nextLeaf);
        return nextLeaf;
    }

    @RequiredReadAction
    public static boolean hasErrorElements(PsiElement element) {
        if (element instanceof PsiErrorElement) {
            return true;
        }

        for (PsiElement child : element.getChildren()) {
            if (hasErrorElements(child)) {
                return true;
            }
        }

        return false;
    }

    @RequiredReadAction
    public static boolean hasErrorElementInRange(PsiFile file, TextRange range) {
        if (range.getStartOffset() < 0) {
            throw new IllegalArgumentException("Range start offset is negative: " + range);
        }
        if (range.getEndOffset() > file.getTextLength()) {
            throw new IllegalArgumentException("Range " + range + " is outside of the file (" + file.getTextLength() + ")");
        }

        PsiElement leaf = file.findElementAt(range.getStartOffset());
        if (leaf == null) {
            return false;
        }
        TextRange leafRange = leaf.getTextRange();
        if (leafRange.getStartOffset() < range.getStartOffset()) {
            leaf = nextLeaf(leaf, true);
            if (leaf == null) {
                return false;
            }
            leafRange = leaf.getTextRange();
        }
        if (leafRange.getStartOffset() < range.getStartOffset()) {
            throw new IllegalStateException("Leaf " + leafRange + " starts before " + range);
        }

        PsiElement stopAt = leaf.getParent();
        while (stopAt != null && !(stopAt instanceof PsiFile) && !stopAt.getTextRange().contains(range)) {
            stopAt = stopAt.getParent();
        }
        if (stopAt instanceof PsiErrorElement) {
            return true;
        }

        if (leafRange.getStartOffset() == range.getStartOffset()) {
            PsiElement prevLeaf = prevLeaf(leaf);
            if (prevLeaf instanceof PsiErrorElement && prevLeaf.getTextLength() == 0) {
                return true;
            }
        }
        if (leafRange.getEndOffset() == range.getEndOffset()) {
            PsiElement nextLeaf = nextLeaf(leaf);
            if (nextLeaf instanceof PsiErrorElement && nextLeaf.getTextLength() == 0) {
                return true;
            }
        }

        int endOffset = leafRange.getEndOffset();
        while (endOffset <= range.getEndOffset()) {
            if (isInsideErrorElement(leaf, stopAt)) {
                return true;
            }
            leaf = nextLeaf(leaf);
            if (leaf == null) {
                return false;
            }
            endOffset += leaf.getTextLength();
        }
        return false;
    }

    private static boolean isInsideErrorElement(PsiElement leaf, @Nullable PsiElement stopAt) {
        PsiElement element = leaf;
        while (element != null && element != stopAt) {
            if (element instanceof PsiErrorElement) {
                return true;
            }
            element = element.getParent();
        }
        return false;
    }

    public static PsiElement[] filterAncestors(PsiElement[] elements) {
        if (LOG.isDebugEnabled()) {
            for (PsiElement element : elements) {
                LOG.debug("element = " + element);
            }
        }

        ArrayList<PsiElement> filteredElements = new ArrayList<>();
        ContainerUtil.addAll(filteredElements, elements);

        int previousSize;
        do {
            previousSize = filteredElements.size();
            outer:
            for (PsiElement element : filteredElements) {
                for (PsiElement element2 : filteredElements) {
                    if (element == element2) {
                        continue;
                    }
                    if (isAncestor(element, element2, false)) {
                        if (LOG.isDebugEnabled()) {
                            LOG.debug("removing " + element2);
                        }
                        filteredElements.remove(element2);
                        break outer;
                    }
                }
            }
        }
        while (filteredElements.size() != previousSize);

        if (LOG.isDebugEnabled()) {
            for (PsiElement element : filteredElements) {
                LOG.debug("filtered element = " + element);
            }
        }

        return PsiUtilCore.toPsiElementArray(filteredElements);
    }

    public static boolean treeWalkUp(
        PsiScopeProcessor processor,
        PsiElement entrance,
        @Nullable PsiElement maxScope,
        ResolveState state
    ) {
        PsiElement prevParent = entrance;
        PsiElement scope = entrance;

        while (scope != null) {
            if (!scope.processDeclarations(processor, state, prevParent, entrance)) {
                return false;
            }

            if (scope == maxScope) {
                break;
            }
            prevParent = scope;
            scope = prevParent.getContext();
        }

        return true;
    }

    public static boolean treeWalkUp(
        PsiElement entrance,
        @Nullable PsiElement maxScope,
        BiPredicate<PsiElement, PsiElement> eachScopeAndLastParent
    ) {
        PsiElement prevParent = null;
        PsiElement scope = entrance;

        while (scope != null) {
            if (!eachScopeAndLastParent.test(scope, prevParent)) {
                return false;
            }

            if (scope == maxScope) {
                break;
            }
            prevParent = scope;
            scope = prevParent.getContext();
        }

        return true;
    }


    public static PsiElement findPrevParent(PsiElement ancestor, PsiElement descendant) {
        PsiElement cur = descendant;
        while (cur != null) {
            PsiElement parent = cur.getParent();
            if (parent == ancestor) {
                return cur;
            }
            cur = parent;
        }
        throw new AssertionError(descendant + " is not a descendant of " + ancestor);
    }

    @RequiredReadAction
    public static List<PsiElement> getInjectedElements(OuterLanguageElement outerLanguageElement) {
        PsiElement psi =
            Objects.requireNonNull(outerLanguageElement.getContainingFile()).getViewProvider().getPsi(outerLanguageElement.getLanguage());
        TextRange injectionRange = outerLanguageElement.getTextRange();
        List<PsiElement> res = new ArrayList<>();

        assert psi != null : outerLanguageElement;
        for (PsiElement element = psi.findElementAt(injectionRange.getStartOffset());
             element != null && injectionRange.intersectsStrict(element.getTextRange());
             element = element.getNextSibling()) {
            res.add(element);
        }

        return res;
    }


    @RequiredReadAction
    public static LanguageVersion getLanguageVersion(PsiElement element) {
        LanguageVersion languageVersion = element.getUserData(LanguageVersion.KEY);
        if (languageVersion != null) {
            return languageVersion;
        }

        Language language = element.getLanguage();
        PsiFile containingFile = element.getContainingFile();
        if (containingFile != null && containingFile != element && containingFile.getLanguage() == language) {
            return containingFile.getLanguageVersion();
        }

        return LanguageCachedValueUtil.getCachedValue(
            element,
            () -> {
                LanguageVersionResolver versionResolver = LanguageVersionResolver.forLanguage(language);
                //noinspection RequiredXAction
                return CachedValueProvider.Result.create(
                    versionResolver.getLanguageVersion(language, element),
                    PsiModificationTracker.MODIFICATION_COUNT
                );
            }
        );
    }

    @Contract("null -> null")
    @RequiredReadAction
    public static @Nullable PsiElement skipWhitespacesForward(@Nullable PsiElement element) {
        return skipSiblingsForward(element, WS);
    }

    @Contract("null -> null")
    @RequiredReadAction
    public static @Nullable PsiElement skipWhitespacesAndCommentsForward(@Nullable PsiElement element) {
        return skipSiblingsForward(element, WS_COMMENTS);
    }

    @SafeVarargs
    @Contract("null, _ -> null")
    @RequiredReadAction
    public static @Nullable PsiElement skipSiblingsForward(@Nullable PsiElement element, Class<? extends PsiElement>... elementClasses) {
        if (element == null) {
            return null;
        }
        for (PsiElement e = element.getNextSibling(); e != null; e = e.getNextSibling()) {
            if (!PsiTreeUtil.instanceOf(e, elementClasses)) {
                return e;
            }
        }
        return null;
    }

    @Contract("null -> null")
    @RequiredReadAction
    public static @Nullable PsiElement skipWhitespacesBackward(@Nullable PsiElement element) {
        return skipSiblingsBackward(element, WS);
    }

    @Contract("null -> null")
    @RequiredReadAction
    public static @Nullable PsiElement skipWhitespacesAndCommentsBackward(@Nullable PsiElement element) {
        return skipSiblingsBackward(element, WS_COMMENTS);
    }

    @RequiredReadAction
    public static @Nullable PsiElement findSiblingForward(PsiElement element,
                                                          IElementType elementType,
                                                          @Nullable Consumer<? super PsiElement> consumer) {
        return findSiblingForward(element, elementType, true, consumer);
    }

    @RequiredReadAction
    public static @Nullable PsiElement findSiblingForward(PsiElement element,
                                                          IElementType elementType,
                                                          boolean strict,
                                                          @Nullable Consumer<? super PsiElement> consumer) {
        for (PsiElement e = strict ? element.getNextSibling() : element; e != null; e = e.getNextSibling()) {
            if (elementType.equals(e.getNode().getElementType())) {
                return e;
            }
            if (consumer != null) consumer.accept(e);
        }
        return null;
    }
    
    @RequiredReadAction
    public static @Nullable PsiElement findSiblingBackward(PsiElement element,
                                                           IElementType elementType,
                                                           @Nullable Consumer<? super PsiElement> consumer) {
        return findSiblingBackward(element, elementType, true, consumer);
    }

    @RequiredReadAction
    public static @Nullable PsiElement findSiblingBackward(PsiElement element,
                                                           IElementType elementType,
                                                           boolean strict,
                                                           @Nullable Consumer<? super PsiElement> consumer) {
        for (PsiElement e = strict ? element.getPrevSibling() : element; e != null; e = e.getPrevSibling()) {
            if (elementType.equals(e.getNode().getElementType())) {
                return e;
            }
            if (consumer != null) {
                consumer.accept(e);
            }
        }
        return null;
    }

    /**
     * Recursively process children elements that are instances of the given class. The root element is processed as well.
     *
     * @param element      root element to process.
     * @param elementClass the class of elements to process. All other elements are skipped.
     * @param processor    processor to consume elements
     * @param <T>          type of elements to process
     * @return {@code true} if processing was not canceled ({@code Processor.execute()} method returned {@code true} for all elements).
     */
    @Contract("null, _, _ -> true")
    @RequiredReadAction
    public static <T extends PsiElement> boolean processElements(@Nullable PsiElement element,
                                                                 Class<T> elementClass,
                                                                 PsiElementProcessor<? super T> processor) {
        return element == null || processElements(element, e -> {
            T t = ObjectUtil.tryCast(e, elementClass);
            return t == null || processor.execute(t);
        });
    }

    /**
     * Recursively process children elements, including the {@code root}.
     *
     * @param root      root element to process
     * @param processor processor to consume elements
     * @return {@code true} if processing was not canceled ({@code Processor.execute()} method returned {@code true} for all elements).
     * @see PsiElementProcessor#execute
     */
    @Contract("null, _ -> true")
    @RequiredReadAction
    public static boolean processElements(@Nullable PsiElement root, PsiElementProcessor<? super PsiElement> processor) {
        if (root == null) {
            return true;
        }
        // walking visitors are not used here because the children/parent relationship is broken in DummyHolders
        Deque<PsiElement> stack = new ArrayDeque<>();
        stack.push(root);
        boolean ret = true;
        while (!stack.isEmpty()) {
            PsiElement element = stack.pop();
            if (!processor.execute(element)) {
                ret = false;
                break;
            }
            PsiElement child = element.getLastChild();
            while (child != null) {
                stack.push(child);
                child = child.getPrevSibling();
            }
        }
        return ret;
    }

    @RequiredReadAction
    public static boolean processElements(PsiElementProcessor<? super PsiElement> processor, PsiElement @Nullable ... elements) {
        if (elements != null) {
            for (PsiElement element : elements) {
                if (!processElements(element, processor)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Contract("null, _ -> null")
    @RequiredReadAction
    @SafeVarargs
    public static @Nullable PsiElement skipSiblingsBackward(@Nullable PsiElement element, Class<? extends PsiElement>... elementClasses) {
        if (element == null) {
            return null;
        }
        for (PsiElement e = element.getPrevSibling(); e != null; e = e.getPrevSibling()) {
            if (!PsiTreeUtil.instanceOf(e, elementClasses)) {
                return e;
            }
        }
        return null;
    }

    @RequiredReadAction
    public static <T extends PsiElement> Iterator<T> childIterator(final PsiElement element, final Class<T> aClass) {
        return new Iterator<>() {
            private @Nullable T next = getChildOfType(element, aClass);

            @Override
            public boolean hasNext() {
                return next != null;
            }

            @Override
            @RequiredReadAction
            public T next() {
                if (next == null) {
                    throw new NoSuchElementException();
                }
                T current = this.next;
                next = getNextSiblingOfType(current, aClass);
                return current;
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException();
            }
        };
    }

    /**
     * Returns the same element in a copy of its ancestor.
     *
     * @param element  an element to find
     * @param root     an ancestor of {@code element}, or the {@code element} itself
     * @param rootCopy a copy of {@code root}
     * @return the element at the same position in {@code rootCopy} as {@code element} in {@code root};
     * null if {@code root} is not an ancestor of {@code element}, or if {@code rootCopy} has a different structure
     */
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T findSameElementInCopy(T element, PsiElement root, PsiElement rootCopy) {
        IntList indices = IntLists.newArrayList();
        for (PsiElement cur = element; cur != root; cur = cur.getParent()) {
            if (cur == null) {
                return null;
            }
            int index = 0;
            for (PsiElement sibling = cur.getPrevSibling(); sibling != null; sibling = sibling.getPrevSibling()) {
                index++;
            }
            indices.add(index);
        }
        PsiElement cur = rootCopy;
        for (int level = indices.size() - 1; level >= 0 && cur != null; level--) {
            cur = cur.getFirstChild();
            for (int i = indices.get(level); i > 0 && cur != null; i--) {
                cur = cur.getNextSibling();
            }
        }
        if (cur == null || !cur.getClass().equals(element.getClass())) {
            return null;
        }
        return (T) cur;
    }

    /**
     * Returns the same element in the file copy.
     *
     * @param element an element to find
     * @param copy    file that must be a copy of {@code element.getContainingFile()}
     * @return found element; null if input element is null
     * @throws IllegalStateException if it's detected that the supplied file is not exact copy of original file.
     *                               The exception is thrown on a best-effort basis, so you cannot rely on it.
     */
    @Contract("null, _ -> null; !null, _ -> !null")
    @RequiredReadAction
    @SuppressWarnings("unchecked")
    public static <T extends PsiElement> @Nullable T findSameElementInCopy(@Nullable T element, PsiFile copy) throws IllegalStateException {
        if (element == null) {
            return null;
        }
        if (element instanceof SyntheticElement syntheticElement) {
            return (T) syntheticElement.findSameElementInCopy(copy);
        }
        IntList offsets = IntLists.newArrayList();
        PsiElement cur = element;
        while (!cur.getClass().equals(copy.getClass())) {
            int pos = 0;
            for (PsiElement sibling = cur.getPrevSibling(); sibling != null; sibling = sibling.getPrevSibling()) {
                pos++;
            }
            offsets.add(pos);
            cur = cur.getParent();
            if (cur == null) {
                throw new IllegalStateException("Cannot find parent file; element class: " + element.getClass());
            }
        }
        cur = copy;
        for (int level = offsets.size() - 1; level >= 0; level--) {
            int pos = offsets.get(level);
            cur = cur.getFirstChild();
            if (cur == null) {
                throw new IllegalStateException("File structure differs: no child");
            }
            for (int i = 0; i < pos; i++) {
                cur = cur.getNextSibling();
                if (cur == null) {
                    throw new IllegalStateException("File structure differs: number of siblings is less than " + pos);
                }
            }
        }
        if (!cur.getClass().equals(element.getClass())) {
            throw new IllegalStateException("File structure differs: " + cur.getClass() + " != " + element.getClass());
        }
        return (T) cur;
    }

    /**
     * @return closest leaf (not necessarily a sibling) before the given element
     * which has non-empty range and is neither a whitespace nor a comment
     */
    @RequiredReadAction
    public static @Nullable PsiElement prevCodeLeaf(PsiElement element) {
        PsiElement prevLeaf = prevLeaf(element, true);
        while (prevLeaf != null && isNonCodeLeaf(prevLeaf)) prevLeaf = prevLeaf(prevLeaf, true);
        return prevLeaf;
    }

    /**
     * @return closest leaf (not necessarily a sibling) after the given element
     * which has non-empty range and is neither a whitespace nor a comment
     */
    @RequiredReadAction
    public static @Nullable PsiElement nextCodeLeaf(PsiElement element) {
        PsiElement nextLeaf = nextLeaf(element, true);
        while (nextLeaf != null && isNonCodeLeaf(nextLeaf)) nextLeaf = nextLeaf(nextLeaf, true);
        return nextLeaf;
    }

    @RequiredReadAction
    private static boolean isNonCodeLeaf(PsiElement leaf) {
        return StringUtil.isEmptyOrSpaces(leaf.getText()) || getNonStrictParentOfType(leaf, PsiComment.class) != null;
    }
}