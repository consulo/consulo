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
package consulo.language.inject.advanced;

import consulo.annotation.access.RequiredReadAction;
import consulo.configurable.Configurable;
import consulo.language.Language;
import consulo.language.file.FileTypeManager;
import consulo.language.inject.advanced.localize.LanguageInjectAdvancedLocalize;
import consulo.language.inject.advanced.ui.GenericInjectionForm;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.project.Project;
import consulo.ui.TextItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.image.Image;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Gregory.Shrago
 */
public abstract class AbstractLanguageInjectionSupport extends LanguageInjectionSupport {
    @Override
    public boolean isApplicableTo(PsiLanguageInjectionHost host) {
        return false;
    }

    @Override
    public boolean useDefaultInjector(PsiLanguageInjectionHost host) {
        return false;
    }

    @Override
    public @Nullable BaseInjection findCommentInjection(PsiElement host, @Nullable SimpleReference<PsiElement> commentRef) {
        return InjectorUtils.findCommentInjection(host, "comment", commentRef);
    }

    @Override
    public boolean addInjectionInPlace(Language language, PsiLanguageInjectionHost psiElement) {
        return false;
    }

    @Override
    public boolean removeInjectionInPlace(PsiLanguageInjectionHost psiElement) {
        return false;
    }

    @Override
    public boolean editInjectionInPlace(PsiLanguageInjectionHost psiElement) {
        return false;
    }

    @Override
    public BaseInjection createInjection(Element element) {
        return new BaseInjection(getId());
    }

    @Override
    public void setupPresentation(BaseInjection injection, TextItemPresentation presentation) {
        presentation.append(StringUtil.notNullize(injection.getDisplayName()));
    }

    @Override
    public Configurable[] createSettings(Project project, Configuration configuration) {
        return new Configurable[0];
    }

    @Override
    public List<InjectionTemplate> getTemplates() {
        return List.of(createGenericTemplate(FileTypeManager.getInstance().getFileTypeByExtension(getId()).getIcon()));
    }

    /**
     * @return a template for injections whose places are patterns
     */
    protected final InjectionTemplate createGenericTemplate(Image icon) {
        String name = StringUtil.capitalize(getId());
        return new InjectionTemplate(LanguageInjectAdvancedLocalize.injectionTemplateGeneric(name), icon, () -> {
            BaseInjection injection = new BaseInjection(getId());
            injection.setDisplayName(LanguageInjectAdvancedLocalize.injectionTemplateGenericName(name).get());
            return injection;
        });
    }

    @RequiredUIAccess
    @Override
    public InjectionForm<?> createForm(Project project, BaseInjection injection) {
        return new GenericInjectionForm(project, injection);
    }

    @RequiredReadAction
    @Override
    public BaseInjection startEditing(Project project, BaseInjection injection) {
        return injection.copy();
    }

    @RequiredReadAction
    @Override
    public BaseInjection finishEditing(Project project, BaseInjection edited, @Nullable BaseInjection original) {
        return edited;
    }

    @Override
    public int hashCode() {
        return getId().hashCode();
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj == this
            || obj instanceof LanguageInjectionSupport that && getId().equals(that.getId());
    }
}
