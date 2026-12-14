// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.ide.impl.idea.ide.actions.searcheverywhere;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationUtil;
import consulo.util.concurrent.coroutine.step.CodeExecution;
import consulo.util.dataholder.UserDataHolder;
import consulo.annotation.access.RequiredReadAction;
import consulo.ide.impl.idea.ide.actions.GotoClassAction;
import consulo.ide.impl.idea.ide.actions.GotoClassPresentationUpdater;
import consulo.ide.impl.idea.ide.util.gotoByName.FilteringGotoByModel;
import consulo.ide.impl.idea.ide.util.gotoByName.GotoClassModel2;
import consulo.ide.impl.idea.ide.util.gotoByName.GotoClassSymbolConfiguration;
import consulo.ide.localize.IdeLocalize;
import consulo.language.DependentLanguage;
import consulo.language.Language;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiUtilCore;
import consulo.language.util.LanguageUtil;
import consulo.localize.LocalizeValue;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.ui.ex.action.AnAction;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @author Konstantin Bulenkov
 */
public class ClassSearchEverywhereContributor extends AbstractGotoSEContributor {
    private static final Pattern ourPatternToDetectAnonymousClasses = Pattern.compile("([.\\w]+)((\\$[\\d]+)*(\\$)?)");
    private static final Pattern ourPatternToDetectMembers = Pattern.compile("(.+)(#)(.*)");

    private final PersistentSearchEverywhereContributorFilter<Language> myFilter;

    public ClassSearchEverywhereContributor(@Nullable Project project, @Nullable PsiElement context) {
        super(project, context);
        myFilter = project == null ? null : createLanguageFilter(project);
    }

    
    @Override
    public String getGroupName() {
        return GotoClassPresentationUpdater.getTabTitle(true);
    }

    
    @Override
    public String getFullGroupName() {
        String[] split = GotoClassPresentationUpdater.getActionTitle().split("/");
        return Arrays.stream(split).map(StringUtil::pluralize).collect(Collectors.joining("/"));
    }

    
    public LocalizeValue includeNonProjectItemsText() {
        return IdeLocalize.checkboxIncludeNonProjectClasses();
    }

    @Override
    public int getSortWeight() {
        return 100;
    }

    
    @Override
    protected FilteringGotoByModel<Language> createModel(Project project) {
        GotoClassModel2 model = new GotoClassModel2(project);
        if (myFilter != null) {
            model.setFilterItems(myFilter.getSelectedElements());
        }
        return model;
    }

    
    @Override
    public List<AnAction> getActions(Runnable onChanged) {
        return doGetActions(includeNonProjectItemsText(), myFilter, onChanged);
    }

    
    @Override
    public String filterControlSymbols(String pattern) {
        if (pattern.indexOf('#') != -1) {
            pattern = applyPatternFilter(pattern, ourPatternToDetectMembers);
        }

        if (pattern.indexOf('$') != -1) {
            pattern = applyPatternFilter(pattern, ourPatternToDetectAnonymousClasses);
        }

        return super.filterControlSymbols(pattern);
    }

    @Override
    public int getElementPriority(Object element, String searchPattern) {
        return super.getElementPriority(element, searchPattern) + 5;
    }

    @Override
    protected PsiElement preparePsi(PsiElement psiElement, int modifiers, String searchText) {
        String path = pathToAnonymousClass(searchText);
        if (path != null) {
            psiElement = GotoClassAction.getElement(psiElement, path);
        }
        return super.preparePsi(psiElement, modifiers, searchText);
    }

    @Override
    @RequiredReadAction
    protected @Nullable Navigatable createExtendedNavigatable(PsiElement psi, String searchText, int modifiers) {
        Navigatable res = super.createExtendedNavigatable(psi, searchText, modifiers);
        if (res != null) {
            return res;
        }

        VirtualFile file = PsiUtilCore.getVirtualFile(psi);
        String memberName = getMemberName(searchText);
        if (file != null && memberName != null) {
            Navigatable delegate = GotoClassAction.findMember(memberName, searchText, psi, file);
            if (delegate != null) {
                return new Navigatable() {
                    @Override
                    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
                        // one navigation, straight to the member; the window is chosen as for the class itself
                        UserDataHolder holder = delegate instanceof UserDataHolder userDataHolder ? userDataHolder : null;
                        return Navigatable.navigationTo(request -> {
                                if (holder != null) {
                                    holder.putUserData(NavigationUtil.USE_CURRENT_WINDOW, openInCurrentWindow(modifiers) ? null : Boolean.TRUE);
                                }
                                return delegate;
                            })
                            .then(CodeExecution.<NavigationResult, NavigationResult>apply(result -> {
                                if (holder != null) {
                                    holder.putUserData(NavigationUtil.USE_CURRENT_WINDOW, null);
                                }
                                return result;
                            }));
                    }

                    @Override
                    public NavigateOptions calcNavigateOptions() {
                        return delegate.calcNavigateOptions();
                    }

                };
            }
        }

        return null;
    }

    private static String pathToAnonymousClass(String searchedText) {
        return pathToAnonymousClass(ourPatternToDetectAnonymousClasses.matcher(searchedText));
    }

    public static @Nullable String pathToAnonymousClass(Matcher matcher) {
        if (matcher.matches()) {
            String path = matcher.group(2);
            if (path != null) {
                path = path.trim();
                if (path.endsWith("$") && path.length() >= 2) {
                    path = path.substring(0, path.length() - 2);
                }
                if (!path.isEmpty()) {
                    return path;
                }
            }
        }

        return null;
    }

    private static String getMemberName(String searchedText) {
        int index = searchedText.lastIndexOf('#');
        if (index == -1) {
            return null;
        }

        String name = searchedText.substring(index + 1).trim();
        return StringUtil.isEmpty(name) ? null : name;
    }

    
    static PersistentSearchEverywhereContributorFilter<Language> createLanguageFilter(Project project) {
        List<Language> items = Language.getRegisteredLanguages()
            .stream()
            .filter(lang -> lang != Language.ANY && !(lang instanceof DependentLanguage))
            .sorted(LanguageUtil.LANGUAGE_COMPARATOR)
            .collect(Collectors.toList());
        GotoClassSymbolConfiguration persistentConfig = GotoClassSymbolConfiguration.getInstance(project);
        return new PersistentSearchEverywhereContributorFilter<>(
            items,
            persistentConfig,
            language -> language.getDisplayName().get(),
            language -> {
                LanguageFileType fileType = language.getAssociatedFileType();
                return fileType != null ? fileType.getIcon() : null;
            }
        );
    }
}
