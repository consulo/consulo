/*
 * Copyright 2000-2013 JetBrains s.r.o.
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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ServiceImpl;
import consulo.language.editor.inspection.*;
import consulo.language.editor.inspection.scheme.InspectionManager;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.InspectionToolWrapper;
import consulo.language.editor.internal.LanguageEditorInternalHelper;
import consulo.language.psi.*;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Singleton
@ServiceImpl
public class InspectionManagerImpl extends InspectionManager {
    private static final Logger LOG = Logger.getInstance(InspectionManagerImpl.class);

    private final Project myProject;
    private @Nullable String myCurrentProfileName;

    @Inject
    public InspectionManagerImpl(Project project) {
        myProject = project;
    }

    @Override
    @RequiredReadAction
    public List<ProblemDescriptor> runLocalToolLocaly(LocalInspectionTool tool, PsiFile file, Object state) {
        ProblemsHolder holder = new ProblemsHolderImpl(this, file, false);
        LocalInspectionToolSession session = new LocalInspectionToolSession(file, 0, file.getTextLength());
        final PsiElementVisitor customVisitor = tool.buildVisitor(holder, false, session, state);
        LOG.assertTrue(!(customVisitor instanceof PsiRecursiveVisitor),
            "The visitor returned from LocalInspectionTool.buildVisitor() must not be recursive: " + customVisitor);

        tool.inspectionStarted(session, false, state);

        file.accept(new PsiRecursiveElementWalkingVisitor() {
            @Override
            public void visitElement(PsiElement element) {
                element.accept(customVisitor);
                super.visitElement(element);
            }
        });

        tool.inspectionFinished(session, holder, state);

        return holder.getResults();
    }

    @Override
    public ProblemsHolder createProblemsHolder(PsiFile file, boolean onTheFly) {
        return new ProblemsHolderImpl(this, file, onTheFly);
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public ProblemDescriptorBuilder newProblemDescriptor(LocalizeValue descriptionTemplate) {
        return new ProblemDescriptorBuilderImpl(descriptionTemplate);
    }

    @Override
    public CommonProblemDescriptor createProblemDescriptor(String descriptionTemplate, QuickFix<? super CommonProblemDescriptor>... fixes) {
        return new CommonProblemDescriptorBase(fixes, LocalizeValue.of(descriptionTemplate));
    }

    @Override
    public ModuleProblemDescriptor createProblemDescriptor(
        String descriptionTemplate,
        Module module,
        QuickFix<? super ModuleProblemDescriptor>... fixes
    ) {
        return new ModuleProblemDescriptorImpl(module, LocalizeValue.of(descriptionTemplate), fixes);
    }

    @Override
    public String getCurrentProfile() {
        if (myCurrentProfileName == null) {
            myCurrentProfileName = InspectionProjectProfileManager.getInstance(getProject()).getInspectionProfile().getName();
        }
        return myCurrentProfileName;
    }

    /**
     * The profile chosen for the inspections the user runs by hand.
     */
    public void setProfile(String name) {
        myCurrentProfileName = name;
    }

    @Override
    public GlobalInspectionContext createNewGlobalContext() {
        return LanguageEditorInternalHelper.getInstance().createGlobalInspectionContext(myProject);
    }

    @Override
    public GlobalInspectionContext createGlobalContext(InspectionToolWrapper tool, @Nullable PsiElement element) {
        return RunInspectionIntention.createContext(tool, myProject, element);
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<?> editInspectionSettings(InspectionProfile profile, String toolShortName) {
        return EditInspectionToolsSettingsAction.editToolSettings(myProject, profile, true, toolShortName);
    }
}
