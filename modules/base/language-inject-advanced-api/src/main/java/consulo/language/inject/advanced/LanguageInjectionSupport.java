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
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.configurable.Configurable;
import consulo.language.Language;
import consulo.language.inject.advanced.ui.InjectionForm;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiLanguageInjectionHost;
import consulo.project.Project;
import consulo.ui.TextItemPresentation;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.dataholder.Key;
import consulo.util.lang.ref.SimpleReference;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;

import java.util.List;
import java.util.function.Predicate;

/**
 * @author Gregory.Shrago
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public abstract class LanguageInjectionSupport {
    public static Key<InjectedLanguage> TEMPORARY_INJECTED_LANGUAGE = Key.create("TEMPORARY_INJECTED_LANGUAGE");
    public static Key<LanguageInjectionSupport> INJECTOR_SUPPORT = Key.create("INJECTOR_SUPPORT");
    public static Key<LanguageInjectionSupport> SETTINGS_EDITOR = Key.create("SETTINGS_EDITOR");

    /**
     * Special hack to {@link PsiLanguageInjectionHost} after
     * calling {@link #addInjectionInPlace(Language, PsiLanguageInjectionHost)} for hiding information hint
     */
    public static final Key<Predicate<PsiLanguageInjectionHost>> FIX_KEY = Key.create("inject fix key");

    public abstract String getId();

    public abstract Class[] getPatternClasses();

    public abstract boolean isApplicableTo(PsiLanguageInjectionHost host);

    public abstract boolean useDefaultInjector(PsiLanguageInjectionHost host);

    public abstract @Nullable BaseInjection findCommentInjection(PsiElement host, @Nullable SimpleReference<PsiElement> commentRef);

    /**
     * @see #FIX_KEY
     */
    public abstract boolean addInjectionInPlace(Language language, PsiLanguageInjectionHost psiElement);

    public abstract boolean removeInjectionInPlace(PsiLanguageInjectionHost psiElement);

    public boolean removeInjection(PsiElement psiElement) {
        return psiElement instanceof PsiLanguageInjectionHost && removeInjectionInPlace((PsiLanguageInjectionHost) psiElement);
    }

    public abstract boolean editInjectionInPlace(PsiLanguageInjectionHost psiElement);

    public abstract BaseInjection createInjection(Element element);

    public abstract void setupPresentation(BaseInjection injection, TextItemPresentation presentation);

    public abstract Configurable[] createSettings(Project project, Configuration configuration);

    /**
     * What the user can add in the settings.
     */
    public abstract List<InjectionTemplate> getTemplates();

    /**
     * @param injection the injection to edit, one {@link #startEditing} has made or a new one of a {@link InjectionTemplate}
     */
    @RequiredUIAccess
    public abstract InjectionForm<?> createForm(Project project, BaseInjection injection);

    /**
     * @return a copy of the injection, of the class {@link #createForm} has the best form for
     */
    @RequiredReadAction
    public abstract BaseInjection startEditing(Project project, BaseInjection injection);

    /**
     * @param edited   what was edited, still of the class {@link #startEditing} has chosen
     * @param original the injection before it was edited, null for a new one
     * @return the injection to store
     */
    @RequiredReadAction
    public abstract BaseInjection finishEditing(Project project, BaseInjection edited, @Nullable BaseInjection original);

    public @Nullable String getHelpId(BaseInjection injection) {
        return null;
    }
}
