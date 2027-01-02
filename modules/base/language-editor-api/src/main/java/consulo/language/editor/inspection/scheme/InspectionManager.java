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
package consulo.language.editor.inspection.scheme;

import consulo.annotation.DeprecationInfo;
import consulo.annotation.UsedInPlugin;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.document.util.TextRange;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.inspection.QuickFix;
import consulo.language.editor.scope.AnalysisScope;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * @author max
 */
@ServiceAPI(ComponentScope.PROJECT)
public abstract class InspectionManager {
    public interface ProblemDescriptorBuilder {
        default ProblemDescriptorBuilder range(PsiElement element) {
            return range(element, element);
        }

        ProblemDescriptorBuilder range(PsiElement element, @Nullable TextRange rangeInElement);

        ProblemDescriptorBuilder range(PsiElement startElement, PsiElement endElement);

        ProblemDescriptorBuilder highlightType(ProblemHighlightType highlightType);

        ProblemDescriptorBuilder afterEndOfLine();

        default ProblemDescriptorBuilder afterEndOfLine(boolean isAfterEndOfLine) {
            return isAfterEndOfLine ? afterEndOfLine() : this;
        }

        ProblemDescriptorBuilder onTheFly();

        default ProblemDescriptorBuilder onTheFly(boolean onTheFly) {
            return onTheFly ? onTheFly() : this;
        }

        default ProblemDescriptorBuilder hideTooltip() {
            return showTooltip(false);
        }

        ProblemDescriptorBuilder showTooltip(boolean showTooltip);

        ProblemDescriptorBuilder withFix(QuickFix<? super ProblemDescriptor> fix);

        default ProblemDescriptorBuilder withOptionalFix(@Nullable QuickFix<? super ProblemDescriptor> fix) {
            return fix != null ? withFix(fix) : this;
        }

        default ProblemDescriptorBuilder withFixes(QuickFix<? super ProblemDescriptor>... fixes) {
            if (fixes == null || fixes.length == 0) {
                return this;
            }
            return fixes.length == 1 ? withFix(fixes[0]) : withFixes(Arrays.asList(fixes));
        }

        ProblemDescriptorBuilder withFixes(Collection<? extends QuickFix<? super ProblemDescriptor>> localQuickFixes);

        @RequiredReadAction
        ProblemDescriptor create();
    }

    public static InspectionManager getInstance(Project project) {
        return project.getInstance(InspectionManager.class);
    }

    public abstract Project getProject();

    /**
     * Used in java plugin
     */
    @UsedInPlugin
    @RequiredReadAction
    public abstract List<ProblemDescriptor> runLocalToolLocaly(
        LocalInspectionTool tool,
        PsiFile file,
        Object state
    );

    @UsedInPlugin
    public abstract ProblemsHolder createProblemsHolder(PsiFile file, boolean onTheFly);

    public abstract ProblemDescriptorBuilder newProblemDescriptor(LocalizeValue descriptionTemplate);

    public abstract ModuleProblemDescriptor createProblemDescriptor(
        String descriptionTemplate,
        Module module,
        QuickFix<? super ModuleProblemDescriptor>... fixes
    );

    public abstract CommonProblemDescriptor createProblemDescriptor(String descriptionTemplate, QuickFix<? super CommonProblemDescriptor>... fixes);

    /**
     * Factory method for ProblemDescriptor. Should be called from LocalInspectionTool.checkXXX() methods.
     *
     * @param psiElement          problem is reported against
     * @param descriptionTemplate problem message. Use <code>#ref</code> for a link to problem piece of code and <code>#loc</code>
     *                            for location in source code.
     * @param fix                 should be null if no fix is provided.
     * @param onTheFly            for local tools on batch run
     */
    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        LocalQuickFix fix,
        ProblemHighlightType highlightType,
        boolean onTheFly
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .onTheFly(onTheFly)
            .withOptionalFix(fix)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        boolean onTheFly,
        LocalQuickFix[] fixes,
        ProblemHighlightType highlightType
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .onTheFly(onTheFly)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        LocalQuickFix[] fixes,
        ProblemHighlightType highlightType,
        boolean onTheFly,
        boolean isAfterEndOfLine
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .afterEndOfLine(isAfterEndOfLine)
            .onTheFly(onTheFly)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement startElement,
        PsiElement endElement,
        String descriptionTemplate,
        ProblemHighlightType highlightType,
        boolean onTheFly,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(startElement, endElement)
            .highlightType(highlightType)
            .onTheFly(onTheFly)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        @Nullable TextRange rangeInElement,
        String descriptionTemplate,
        ProblemHighlightType highlightType,
        boolean onTheFly,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement, rangeInElement)
            .highlightType(highlightType)
            .onTheFly(onTheFly)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        boolean showTooltip,
        ProblemHighlightType highlightType,
        boolean onTheFly,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .showTooltip(showTooltip)
            .onTheFly(onTheFly)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        LocalQuickFix fix,
        ProblemHighlightType highlightType
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .withOptionalFix(fix)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        LocalQuickFix[] fixes,
        ProblemHighlightType highlightType
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        LocalQuickFix[] fixes,
        ProblemHighlightType highlightType,
        boolean isAfterEndOfLine
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .afterEndOfLine(isAfterEndOfLine)
            .highlightType(highlightType)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement startElement,
        PsiElement endElement,
        String descriptionTemplate,
        ProblemHighlightType highlightType,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(startElement, endElement)
            .highlightType(highlightType)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        TextRange rangeInElement,
        String descriptionTemplate,
        ProblemHighlightType highlightType,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement, rangeInElement)
            .highlightType(highlightType)
            .withFixes(fixes)
            .create();
    }

    @Deprecated
    @DeprecationInfo("Use #newProblemDescriptor()...create()")
    @RequiredReadAction
    public ProblemDescriptor createProblemDescriptor(
        PsiElement psiElement,
        String descriptionTemplate,
        boolean showTooltip,
        ProblemHighlightType highlightType,
        LocalQuickFix... fixes
    ) {
        return newProblemDescriptor(LocalizeValue.of(descriptionTemplate))
            .range(psiElement)
            .highlightType(highlightType)
            .showTooltip(showTooltip)
            .withFixes(fixes)
            .create();
    }

    public abstract GlobalInspectionContext createNewGlobalContext();

    /**
     * Creates a context which runs the inspection alone, with the settings it has for the element.
     *
     * @param element null to take the settings of the project
     * @see GlobalInspectionContext#doInspections(AnalysisScope)
     */
    public abstract GlobalInspectionContext createGlobalContext(InspectionToolWrapper tool, @Nullable PsiElement element);

    /**
     * Opens the settings of the inspections with the inspection selected.
     *
     * @return completes when the settings are closed
     */
    @RequiredUIAccess
    public abstract CompletableFuture<?> editInspectionSettings(InspectionProfile profile, String toolShortName);

    public abstract String getCurrentProfile();
}
