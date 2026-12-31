/*
 * Copyright 2000-2009 JetBrains s.r.o.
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

package consulo.ide.impl.idea.codeInspection.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.reference.RefElement;
import consulo.language.editor.inspection.reference.RefEntity;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.rawHighlight.SeverityRegistrar;
import consulo.language.psi.PsiElement;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.image.Image;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.Map;

import static consulo.language.editor.inspection.ProblemDescriptorUtil.TRIM_AT_TREE_END;

/**
 * @author max
 */
public class ProblemDescriptionNode extends InspectionTreeNode {
    protected RefEntity myElement;
    private final CommonProblemDescriptor myDescriptor;
    protected final InspectionToolWrapper myToolWrapper;
    
    protected final InspectionToolPresentation myPresentation;

    public ProblemDescriptionNode(
        Object userObject,
        InspectionToolWrapper toolWrapper,
        InspectionToolPresentation presentation
    ) {
        this(userObject, null, null, toolWrapper, presentation);
    }

    public ProblemDescriptionNode(
        RefEntity element,
        CommonProblemDescriptor descriptor,
        InspectionToolWrapper toolWrapper,
        InspectionToolPresentation presentation
    ) {
        this(descriptor, element, descriptor, toolWrapper, presentation);
    }

    private ProblemDescriptionNode(
        Object userObject,
        RefEntity element,
        CommonProblemDescriptor descriptor,
        InspectionToolWrapper toolWrapper,
        InspectionToolPresentation presentation
    ) {
        super(userObject);
        myElement = element;
        myDescriptor = descriptor;
        myToolWrapper = toolWrapper;
        myPresentation = presentation;
    }

    public @Nullable RefEntity getElement() {
        return myElement;
    }

    public @Nullable CommonProblemDescriptor getDescriptor() {
        return myDescriptor;
    }

    @Override
    public Image getIcon() {
        if (myDescriptor instanceof ProblemDescriptor problemDescriptor) {
            ProblemHighlightType problemHighlightType = problemDescriptor.getHighlightType();
            if (problemHighlightType == ProblemHighlightType.ERROR) {
                return PlatformIconGroup.generalError();
            }
            if (problemHighlightType == ProblemHighlightType.GENERIC_ERROR_OR_WARNING) {
                return PlatformIconGroup.generalWarning();
            }
        }
        return PlatformIconGroup.generalInformation();
    }

    @Override
    public int getProblemCount() {
        return 1;
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        if (myElement instanceof RefElement && !myElement.isValid()) {
            return false;
        }
        if (getDescriptor() instanceof ProblemDescriptor descriptor) {
            PsiElement psiElement = descriptor.getPsiElement();
            return psiElement != null && psiElement.isValid();
        }
        return true;
    }

    @Override
    public boolean isResolved() {
        return myElement instanceof RefElement && getPresentation().isProblemResolved(myElement, getDescriptor());
    }

    @Override
    public void ignoreElement() {
        InspectionToolPresentation presentation = getPresentation();
        presentation.ignoreCurrentElementProblem(getElement(), getDescriptor());
    }

    @Override
    public void amnesty() {
        InspectionToolPresentation presentation = getPresentation();
        presentation.amnesty(getElement());
    }

    
    private InspectionToolPresentation getPresentation() {
        return myPresentation;
    }

    @Override
    public FileStatus getNodeStatus() {
        if (myElement instanceof RefElement) {
            return getPresentation().getProblemStatus(myDescriptor);
        }
        return FileStatus.NOT_CHANGED;
    }

    @Override
    @RequiredReadAction
    public String toString() {
        CommonProblemDescriptor descriptor = getDescriptor();
        if (descriptor == null) {
            return "";
        }
        PsiElement element = descriptor instanceof ProblemDescriptor descriptor1 ? descriptor1.getPsiElement() : null;

        return ProblemDescriptorUtil.renderDescriptionMessage(descriptor, element, TRIM_AT_TREE_END).get();
    }

    @Override
    @RequiredReadAction
    protected void collectProblemLevels(Map<HighlightDisplayLevel, Integer> levels) {
        if (isValid() && !isResolved()) {
            levels.merge(getLevel(), 1, Integer::sum);
        }
    }

    @RequiredReadAction
    private HighlightDisplayLevel getLevel() {
        HighlightSeverity severity = getElement() instanceof RefElement element ? myPresentation.getSeverity(element) : null;
        if (severity == null) {
            return myToolWrapper.getDefaultLevel();
        }
        if (getDescriptor() instanceof ProblemDescriptor descriptor) {
            SeverityRegistrar registrar = SeverityRegistrarImpl.getSeverityRegistrar(myPresentation.getContext().getProject());
            HighlightInfoType type = ProblemDescriptorUtil.highlightTypeFromDescriptor(descriptor, severity, registrar);
            return HighlightDisplayLevel.find(type.getSeverity(descriptor.getPsiElement()));
        }
        return HighlightDisplayLevel.find(severity);
    }

    @Override
    @RequiredReadAction
    public @Nullable RefEntity getContainingFileLocalEntity() {
        return getElement();
    }
}
