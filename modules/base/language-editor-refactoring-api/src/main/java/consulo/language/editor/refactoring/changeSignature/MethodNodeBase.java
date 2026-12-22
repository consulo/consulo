/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package consulo.language.editor.refactoring.changeSignature;

import consulo.annotation.access.RequiredReadAction;
import consulo.component.util.Iconable;
import consulo.language.icon.IconDescriptorUpdaters;
import consulo.language.psi.PsiElement;
import consulo.project.Project;
import consulo.ui.TextItemPresentation;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A method in the caller tree of {@link CallerChooserBase}. Its children are its callers. They and the text of the
 * node are computed once, under a read action, and kept, so a chooser opened again over the same root shows the
 * tree as it was left.
 */
public abstract class MethodNodeBase<M extends PsiElement> {
    protected final @Nullable M myMethod;
    protected final Set<M> myCalled;
    protected final Project myProject;

    private @Nullable MethodNodeBase<M> myParent;
    private volatile @Nullable List<MethodNodeBase<M>> myChildren;
    private volatile @Nullable MethodNodePresentation myPresentation;
    private boolean myChecked;

    protected abstract MethodNodeBase<M> createNode(M caller, HashSet<M> called);

    @RequiredReadAction
    protected abstract List<M> computeCallers();

    @RequiredReadAction
    protected abstract void customizeRendererText(TextItemPresentation presentation);

    protected MethodNodeBase(@Nullable M method, Set<M> called, Project project) {
        myMethod = method;
        myCalled = called;
        myProject = project;
    }

    @RequiredReadAction
    final List<MethodNodeBase<M>> getOrComputeChildren() {
        List<MethodNodeBase<M>> children = myChildren;
        if (children != null) {
            return children;
        }

        children = new ArrayList<>();
        M method = myMethod;
        if (method != null) {
            for (M caller : computeCallers()) {
                HashSet<M> called = new HashSet<>(myCalled);
                called.add(method);
                MethodNodeBase<M> child = createNode(caller, called);
                child.myParent = this;
                child.computePresentation();
                children.add(child);
            }
        }
        myChildren = children;
        return children;
    }

    @RequiredReadAction
    final void computePresentation() {
        if (myPresentation != null) {
            return;
        }

        MethodNodePresentation presentation = new MethodNodePresentation();
        M method = myMethod;
        if (method != null) {
            presentation.withIcon(IconDescriptorUpdaters.getIcon(method, Iconable.ICON_FLAG_VISIBILITY | Iconable.ICON_FLAG_READ_STATUS));
            customizeRendererText(presentation);
        }
        myPresentation = presentation;
    }

    final void render(TextItemPresentation presentation) {
        MethodNodePresentation recorded = myPresentation;
        if (recorded != null) {
            recorded.renderTo(presentation);
        }
    }

    /**
     * The callers computed so far, or an empty list when they were never asked for.
     */
    public List<MethodNodeBase<M>> getLoadedChildren() {
        List<MethodNodeBase<M>> children = myChildren;
        return children == null ? List.of() : children;
    }

    public @Nullable MethodNodeBase<M> getParent() {
        return myParent;
    }

    public boolean isChecked() {
        return myChecked;
    }

    public void setChecked(boolean checked) {
        myChecked = checked;
    }

    public @Nullable M getMethod() {
        return myMethod;
    }

    public @Nullable PsiElement getElementToSearch() {
        return getMethod();
    }
}
