/*
 * Copyright 2013-2026 consulo.io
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
package consulo.sandboxPlugin.lang.refactoring.changeSignature;

import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.ui.UsageViewDescriptorAdapter;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiFileFactory;
import consulo.language.psi.PsiReference;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.sandboxPlugin.lang.SandLanguage;
import consulo.sandboxPlugin.lang.psi.SandClass;
import consulo.sandboxPlugin.lang.psi.SandExtendsRef;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Rewrites a sand class: its name, base class and parameter strings. Classes extending it follow the new name, and
 * the classes picked for propagation get the added parameters too.
 *
 * @author VISTALL
 * @since 2026-12-22
 */
public class SandChangeSignatureProcessor extends BaseRefactoringProcessor {
    private final SandClass myClass;
    private final String myNewName;
    private final String myNewBaseName;
    private final List<SandParameterInfo> myParameters;
    private final Set<SandClass> myPropagateTo;

    public SandChangeSignatureProcessor(
        Project project,
        SandClass sandClass,
        String newName,
        String newBaseName,
        List<SandParameterInfo> parameters,
        @Nullable Set<SandClass> propagateTo
    ) {
        super(project);
        myClass = sandClass;
        myNewName = newName;
        myNewBaseName = newBaseName;
        myParameters = List.copyOf(parameters);
        myPropagateTo = propagateTo == null ? Set.of() : Set.copyOf(propagateTo);
    }

    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(UsageInfo[] usages) {
        return new UsageViewDescriptorAdapter() {
            @Override
            public PsiElement[] getElements() {
                return new PsiElement[]{myClass};
            }

            @Override
            public String getProcessedElementsHeader() {
                return "Class to change signature";
            }
        };
    }

    @Override
    @RequiredReadAction
    protected UsageInfo[] findUsages() {
        List<UsageInfo> usages = new ArrayList<>();
        for (PsiReference reference : ReferencesSearch.search(myClass).findAll()) {
            usages.add(new UsageInfo(reference));
        }
        return usages.toArray(UsageInfo.EMPTY_ARRAY);
    }

    @Override
    @RequiredReadAction
    protected void performRefactoring(UsageInfo[] usages) {
        String oldName = myClass.getName();
        if (!myNewName.equals(oldName)) {
            for (UsageInfo usage : usages) {
                if (usage.getElement() instanceof SandExtendsRef ref) {
                    SandClass dummy = createClass("class Dummy : " + myNewName + " {}");
                    ref.replace(Objects.requireNonNull(PsiTreeUtil.getChildOfType(dummy, SandExtendsRef.class)));
                }
            }
        }

        List<SandParameterInfo> added = new ArrayList<>();
        for (SandParameterInfo parameter : myParameters) {
            if (parameter.getOldIndex() < 0) {
                added.add(parameter);
            }
        }

        for (SandClass caller : myPropagateTo) {
            if (caller.isValid()) {
                SandMethodDescriptor descriptor = new SandMethodDescriptor(caller);
                List<SandParameterInfo> parameters = new ArrayList<>(descriptor.getParameters());
                parameters.addAll(added);
                caller.replace(createClass(buildText(descriptor.getName(), descriptor.getBaseName(), parameters)));
            }
        }

        myClass.replace(createClass(buildText(myNewName, myNewBaseName, myParameters)));
    }

    private SandClass createClass(String text) {
        PsiFile file = PsiFileFactory.getInstance(myProject).createFileFromText("dummy.sand", SandLanguage.INSTANCE, text);
        return Objects.requireNonNull(PsiTreeUtil.findChildOfType(file, SandClass.class));
    }

    public static String buildText(String name, String baseName, List<SandParameterInfo> parameters) {
        StringBuilder builder = new StringBuilder("class ").append(name);
        if (!baseName.isEmpty()) {
            builder.append(" : ").append(baseName);
        }
        builder.append(" {");
        for (SandParameterInfo parameter : parameters) {
            String type = parameter.getTypeText().trim();
            builder.append("\n    \"").append(type.isEmpty() ? parameter.getName() : type + " " + parameter.getName()).append("\"");
        }
        builder.append(parameters.isEmpty() ? "}" : "\n}");
        return builder.toString();
    }

    @Override
    protected LocalizeValue getCommandName() {
        return LocalizeValue.localizeTODO("Change signature of " + myNewName);
    }
}
