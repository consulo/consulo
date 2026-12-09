// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.impl.internal.psi.pointer;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.ApplicationManager;
import consulo.application.util.LowMemoryWatcher;
import consulo.application.util.function.CommonProcessors;
import consulo.document.event.DocumentEvent;
import consulo.document.impl.FrozenDocument;
import consulo.document.util.Segment;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jetbrains.annotations.TestOnly;
import org.jspecify.annotations.Nullable;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

class SmartPointerTracker {
    private static final ReferenceQueue<SmartPsiElementPointerImpl> ourQueue = new ReferenceQueue<>();

    private int nextAvailableIndex;
    private int size;
    private PointerReference[] references = new PointerReference[10];
    private final MarkerCache markerCache = new MarkerCache(this);
    private boolean mySorted;

    static {
        LowMemoryWatcher.register(SmartPointerTracker::processQueue, ApplicationManager.getApplication());
    }

    synchronized boolean addReference(PointerReference reference, SmartPsiElementPointerImpl pointer) {
        if (!isActual(reference.file, reference.key)) {
            // this pointer list has been removed by another thread; clients should get/create an up-to-date list and try adding to it
            return false;
        }

        if (needsExpansion() || isTooSparse()) {
            resize();
            if (!isActual(reference.file, reference.key)) {
                throw new AssertionError();
            }
        }

        if (references[nextAvailableIndex] != null) {
            throw new AssertionError(references[nextAvailableIndex]);
        }
        storePointerReference(references, nextAvailableIndex++, reference);
        size++;
        mySorted = false;
        if (((SelfElementInfo) pointer.getElementInfo()).hasRange()) {
            markerCache.rangeChanged();
        }
        return true;
    }

    private boolean isActual(VirtualFile file, Key<SmartPointerTracker> key) {
        return file.getUserData(key) == this;
    }

    private boolean needsExpansion() {
        return nextAvailableIndex >= references.length;
    }

    private boolean isTooSparse() {
        return nextAvailableIndex > size * 2;
    }

    private void resize() {
        PointerReference[] newReferences = new PointerReference[size * 3 / 2 + 1];
        int index = 0;
        // don't use processAlivePointers/removeReference since it can unregister the whole pointer list, and we're not prepared to that
        for (PointerReference ref : references) {
            if (ref != null) {
                storePointerReference(newReferences, index++, ref);
            }
        }
        assert index == size : index + " != " + size;
        references = newReferences;
        nextAvailableIndex = index;
    }

    synchronized void removeReference(PointerReference reference) {
        int index = reference.index;
        if (index < 0) {
            return;
        }

        assertActual(reference.file, reference.key);
        if (references[index] != reference) {
            throw new AssertionError("At " + index + " expected " + reference + ", found " + references[index]);
        }
        references[index].index = -1;
        references[index] = null;
        if (--size == 0) {
            disconnectTracker(reference.file, reference.key);
        }
    }

    private void disconnectTracker(VirtualFile file, Key<SmartPointerTracker> key) {
        if (!file.replace(key, this, null)) {
            throw new IllegalStateException("Couldn't clear smart pointer tracker " + this + ", current " + file.getUserData(key));
        }
    }

    private void assertActual(VirtualFile file, Key<SmartPointerTracker> refKey) {
        if (!isActual(file, refKey)) {
            SmartPointerTracker another = file.getUserData(refKey);
            throw new AssertionError("Smart pointer list mismatch:" + " size=" + size + ", ref.key=" + refKey + (another != null ? "; has another pointer list with size " + another.size : ""));
        }
    }

    private void processAlivePointers(Predicate<? super SmartPsiElementPointerImpl<?>> processor) {
        for (int i = 0; i < nextAvailableIndex; i++) {
            PointerReference ref = references[i];
            if (ref == null) {
                continue;
            }

            if (!isActual(ref.file, ref.key)) {
                throw new AssertionError();
            }
            SmartPsiElementPointerImpl<?> pointer = ref.get();
            if (pointer == null) {
                removeReference(ref);
                continue;
            }

            if (!processor.test(pointer)) {
                return;
            }
        }
    }

    private void ensureSorted() {
        if (!mySorted) {
            List<SmartPsiElementPointerImpl<?>> pointers = new ArrayList<>();
            processAlivePointers(new CommonProcessors.CollectProcessor<>(pointers));
            if (size != pointers.size()) {
                throw new AssertionError();
            }

            pointers.sort((p1, p2) -> MarkerCache.INFO_COMPARATOR.compare(
                (SelfElementInfo) p1.getElementInfo(),
                (SelfElementInfo) p2.getElementInfo()
            ));

            for (int i = 0; i < pointers.size(); i++) {
                //noinspection ConstantConditions
                storePointerReference(references, i, pointers.get(i).pointerReference);
            }
            Arrays.fill(references, pointers.size(), nextAvailableIndex, null);
            nextAvailableIndex = pointers.size();
            mySorted = true;
        }
    }

    synchronized void updateMarkers(FrozenDocument frozen, List<? extends DocumentEvent> events) {
        boolean stillSorted = markerCache.updateMarkers(frozen, events);
        if (!stillSorted) {
            mySorted = false;
        }
    }

    synchronized @Nullable Segment getUpdatedRange(SelfElementInfo info, FrozenDocument document, List<? extends DocumentEvent> events) {
        return markerCache.getUpdatedRange(info, document, events);
    }

    synchronized @Nullable Segment getUpdatedRange(
        PsiFile containingFile,
        Segment segment,
        boolean isSegmentGreedy,
        FrozenDocument frozen,
        List<? extends DocumentEvent> events
    ) {
        return MarkerCache.getUpdatedRange(containingFile, segment, isSegmentGreedy, frozen, events);
    }

    synchronized void switchStubToAst(AnchorElementInfo info, PsiElement element) {
        info.switchToTreeRange(element);
        markerCache.rangeChanged();
        mySorted = false;
    }

    synchronized void fastenBelts(SmartPointerManagerImpl manager) {
        processQueue();
        processAlivePointers(pointer -> {
            pointer.getElementInfo().fastenBelt(manager);
            return true;
        });
    }

    @RequiredReadAction
    synchronized void updatePointerTargetsAfterReparse() {
        processAlivePointers(pointer -> {
            if (!(pointer instanceof SmartPsiFileRangePointerImpl)) {
                updatePointerTarget(pointer, pointer.getPsiRange());
            }
            return true;
        });
    }

    @RequiredReadAction
    private static <E extends PsiElement> void updatePointerTarget(SmartPsiElementPointerImpl<E> pointer, @Nullable Segment pointerRange) {
        E cachedElement = pointer.getCachedElement();
        if (cachedElement == null) {
            return;
        }

        boolean cachedValid = cachedElement.isValid();
        if (cachedValid) {
            if (pointerRange == null) {
                // document change could be damaging, but if PSI survived after reparse, let's point to it
                ((SelfElementInfo) pointer.getElementInfo()).switchToAnchor(cachedElement);
                return;
            }
            // after reparse and its complex tree diff, the element might have "moved" to other range
            // but if an element of the same type can still be found at the old range, let's point there
            if (pointerRange.equals(cachedElement.getTextRange())) {
                return;
            }
        }

        E actual = pointer.doRestoreElement();
        if (actual == null && cachedValid && ((SelfElementInfo) pointer.getElementInfo()).updateRangeToPsi(pointerRange, cachedElement)) {
            return;
        }

        if (actual != cachedElement) {
            pointer.cacheElement(actual);
        }
    }

    private static void storePointerReference(PointerReference[] references, int index, PointerReference ref) {
        references[index] = ref;
        ref.index = index;
    }

    synchronized List<SelfElementInfo> getSortedInfos() {
        ensureSorted();

        List<SelfElementInfo> infos = new ArrayList<>(size);
        processAlivePointers(pointer -> {
            SelfElementInfo info = (SelfElementInfo) pointer.getElementInfo();
            if (!info.hasRange()) {
                return false;
            }

            infos.add(info);
            return true;
        });
        return infos;
    }

    @TestOnly
    synchronized int getSize() {
        return size;
    }

    static class PointerReference extends WeakReference<SmartPsiElementPointerImpl<?>> {

        final VirtualFile file;

        final Key<SmartPointerTracker> key;
        private int index = -2;

        PointerReference(SmartPsiElementPointerImpl<?> pointer, VirtualFile containingFile, Key<SmartPointerTracker> key) {
            super(pointer, ourQueue);
            file = containingFile;
            this.key = key;
            pointer.pointerReference = this;
        }
    }

    static void processQueue() {
        while (true) {
            PointerReference reference = (PointerReference) ourQueue.poll();
            if (reference == null) {
                break;
            }

            if (reference.get() != null) {
                throw new IllegalStateException("Queued reference has referent!");
            }

            SmartPointerTracker pointers = reference.file.getUserData(reference.key);
            if (pointers != null) {
                pointers.removeReference(reference);
            }
        }
    }
}
