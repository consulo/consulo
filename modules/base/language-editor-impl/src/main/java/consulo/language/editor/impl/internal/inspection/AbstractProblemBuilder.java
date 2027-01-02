/*
 * Copyright 2013-2024 consulo.io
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
package consulo.language.editor.impl.internal.inspection;

import consulo.document.util.TextRange;
import consulo.language.editor.inspection.ProblemBuilder;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.ProblemHighlightType;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.util.collection.SmartList;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * @author UNV
 * @since 2024-11-03
 */
public abstract class AbstractProblemBuilder implements ProblemBuilder {
    protected final LocalizeValue myDescriptionTemplate;
    protected PsiElement myStartElement, myEndElement;
    protected TextRange myRangeInElement;
    protected ProblemHighlightType myHighlightType = ProblemHighlightType.GENERIC_ERROR_OR_WARNING;
    protected boolean myIsAfterEndOfLine = false;
    protected boolean myOnTheFly = false;
    protected boolean myShowTooltip = true;
    protected @Nullable List<QuickFix<? super ProblemDescriptor>> myLocalQuickFixes = null;

    public AbstractProblemBuilder(LocalizeValue descriptionTemplate) {
        myDescriptionTemplate = descriptionTemplate;
    }

    
    @Override
    public AbstractProblemBuilder range(PsiElement element, @Nullable TextRange rangeInElement) {
        myStartElement = myEndElement = element;
        myRangeInElement = rangeInElement;
        return this;
    }

    
    @Override
    public AbstractProblemBuilder range(PsiElement startElement, PsiElement endElement) {
        myStartElement = startElement;
        myEndElement = endElement;
        myRangeInElement = null;
        return this;
    }

    
    @Override
    public AbstractProblemBuilder highlightType(ProblemHighlightType highlightType) {
        myHighlightType = highlightType;
        return this;
    }

    
    @Override
    public AbstractProblemBuilder afterEndOfLine() {
        myIsAfterEndOfLine = true;
        return this;
    }

    
    @Override
    public AbstractProblemBuilder onTheFly() {
        myOnTheFly = true;
        return this;
    }

    
    @Override
    public AbstractProblemBuilder showTooltip(boolean showTooltip) {
        myShowTooltip = showTooltip;
        return this;
    }

    
    @Override
    public ProblemBuilder withFix(QuickFix<? super ProblemDescriptor> fix) {
        nonNullLocalQuickFixes().add(fix);
        return this;
    }

    
    @Override
    public ProblemBuilder withFixes(Collection<? extends QuickFix<? super ProblemDescriptor>> localQuickFixes) {
        nonNullLocalQuickFixes().addAll(localQuickFixes);
        return this;
    }

    protected List<QuickFix<? super ProblemDescriptor>> nonNullLocalQuickFixes() {
        if (myLocalQuickFixes == null) {
            myLocalQuickFixes = new SmartList<>();
        }
        return myLocalQuickFixes;
    }
}