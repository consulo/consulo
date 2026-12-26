/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.language.codeStyle;

import consulo.application.Application;
import consulo.component.internal.JsonStateComponent;
import consulo.component.util.ModificationTracker;
import consulo.component.util.SimpleModificationTracker;
import consulo.disposer.Disposable;
import consulo.language.codeStyle.event.CodeStyleSettingsChangeEvent;
import consulo.language.codeStyle.event.CodeStyleSettingsListener;
import consulo.language.codeStyle.internal.state.CodeStyleManagerState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.internal.state.LoadedSchemeState;
import consulo.language.psi.PsiFile;
import consulo.project.Project;
import consulo.proxy.EventDispatcher;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

public class CodeStyleSettingsManager implements JsonStateComponent<CodeStyleManagerState> {
    public volatile CodeStyleSettings PER_PROJECT_SETTINGS = null;
    public volatile boolean USE_PER_PROJECT_SETTINGS = false;
    public volatile String PREFERRED_PROJECT_CODE_STYLE = null;
    private volatile CodeStyleSettings myTemporarySettings;
    private volatile boolean myIsLoaded = false;
    private final LoadedSchemeState myProjectSettingsState = new LoadedSchemeState();

    private final SimpleModificationTracker myTracker = new SimpleModificationTracker();
    private final EventDispatcher<CodeStyleSettingsListener> myEventDispatcher = EventDispatcher.create(CodeStyleSettingsListener.class);

    public static CodeStyleSettingsManager getInstance(@Nullable Project project) {
        if (project == null || project.isDefault()) {
            return getInstance();
        }
        return ProjectCodeStyleSettingsManager.getInstance(project);
    }

    public static CodeStyleSettingsManager getInstance() {
        return Application.get().getInstance(AppCodeStyleSettingsManager.class);
    }

    @SuppressWarnings({"UnusedDeclaration"})
    public CodeStyleSettingsManager(Project project) {
    }

    public CodeStyleSettingsManager() {
    }

    public static CodeStyleSettings getSettings(@Nullable Project project) {
        return getInstance(project).getCurrentSettings();
    }

    public CodeStyleSettings getCurrentSettings() {
        CodeStyleSettings temporarySettings = myTemporarySettings;
        if (temporarySettings != null) {
            return temporarySettings;
        }
        CodeStyleSettings projectSettings = PER_PROJECT_SETTINGS;
        if (USE_PER_PROJECT_SETTINGS && projectSettings != null) {
            return projectSettings;
        }
        return CodeStyleSchemes.getInstance().findPreferredScheme(PREFERRED_PROJECT_CODE_STYLE).getCodeStyleSettings();
    }

    @Override
    public CodeStyleManagerState getState() {
        CodeStyleManagerState state = new CodeStyleManagerState();
        CodeStyleSettings projectSettings = PER_PROJECT_SETTINGS;
        if (projectSettings != null) {
            state.copySettingsFrom(myProjectSettingsState.getState(projectSettings));
        }
        state.usePerProjectSettings = USE_PER_PROJECT_SETTINGS;
        state.preferredScheme = PREFERRED_PROJECT_CODE_STYLE;
        return state;
    }

    @Override
    public void loadState(CodeStyleManagerState state) {
        USE_PER_PROJECT_SETTINGS = state.usePerProjectSettings;
        PREFERRED_PROJECT_CODE_STYLE = state.preferredScheme;
        if (state.hasProjectSettings()) {
            CodeStyleSettings projectSettings = new CodeStyleSettings();
            myProjectSettingsState.load(projectSettings, state);
            PER_PROJECT_SETTINGS = projectSettings;
        }
        else {
            PER_PROJECT_SETTINGS = null;
        }
        myIsLoaded = true;
    }

    @Override
    public CodeStyleManagerState readXmlState(Element element) {
        return CodeStyleXml.readManager(element);
    }

    public CodeStyleSettings getTemporarySettings() {
        return myTemporarySettings;
    }

    public void setTemporarySettings(CodeStyleSettings settings) {
        myTemporarySettings = settings;
    }

    public void dropTemporarySettings() {
        myTemporarySettings = null;
    }

    public boolean isLoaded() {
        return myIsLoaded;
    }

    @Deprecated
    public void addListener(CodeStyleSettingsListener listener) {
        myEventDispatcher.addListener(listener);
    }

    public void addListener(CodeStyleSettingsListener listener, Disposable disposable) {
        myEventDispatcher.addListener(listener, disposable);
    }

    /**
     * Increase current project's code style modification tracker and notify all the listeners on changed code style. The
     * method must be called if project code style is changed programmatically so that editors and etc. are aware of
     * code style update and refresh their settings accordingly.
     *
     * @see CodeStyleSettingsListener
     * @see #addListener(CodeStyleSettingsListener, Disposable)
     */
    public final void notifyCodeStyleSettingsChanged() {
        updateSettingsTracker();
        fireCodeStyleSettingsChanged(null);
    }

    public void updateSettingsTracker() {
        CodeStyleSettings settings = getCurrentSettings();
        settings.getModificationTracker().incModificationCount();

        myTracker.incModificationCount();
    }

    public void fireCodeStyleSettingsChanged(@Nullable PsiFile file) {
        myEventDispatcher.getMulticaster().codeStyleSettingsChanged(new CodeStyleSettingsChangeEvent(file));
    }

    public final ModificationTracker getModificationTracker() {
        return myTracker;
    }
}
