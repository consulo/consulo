// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.bookmark.impl.internal.provider;

import consulo.annotation.access.RequiredReadAction;
import consulo.bookmark.Bookmark;
import consulo.module.Module;
import consulo.module.ModuleManager;
import consulo.navigation.NavigateOptions;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.project.Project;
import consulo.project.ui.view.internal.ProjectSettingsService;
import consulo.util.concurrent.coroutine.Coroutine;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

class ModuleBookmark implements Bookmark {
    private final ModuleBookmarkProvider myProvider;
    private final String myName;
    private final boolean myGroup;

    ModuleBookmark(ModuleBookmarkProvider provider, String name, boolean isGroup) {
        myProvider = provider;
        myName = name;
        myGroup = isGroup;
    }

    @Override
    public ModuleBookmarkProvider getProvider() {
        return myProvider;
    }

    String getName() {
        return myName;
    }

    boolean isGroup() {
        return myGroup;
    }

    @Override
    public Map<String, String> getAttributes() {
        return Map.of(myGroup ? "group" : "module", myName);
    }

    @Override
    @RequiredReadAction
    public ModuleNode createNode() {
        return new ModuleNode(myProvider.getProject(), this);
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.NAVIGATE;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.uiNavigation(request -> {
            Project project = myProvider.getProject();
            ProjectSettingsService service = ProjectSettingsService.getInstance(project);
            Module module = ModuleManager.getInstance(project).findModuleByName(myName);
            if (module != null && service.canOpenModuleSettings()) {
                service.openModuleSettings(module);
            }
            else {
                service.openProjectSettings();
            }
        });
    }

    @Override
    public int hashCode() {
        return Objects.hash(myProvider, myName, myGroup);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other == this
            || other instanceof ModuleBookmark that
            && that.myProvider.equals(myProvider)
            && that.myGroup == myGroup
            && that.myName.equals(myName);
    }

    @Override
    public String toString() {
        return "ModuleBookmark(" + (myGroup ? "group=" : "module=") + myName + ",provider=" + myProvider + ")";
    }
}
