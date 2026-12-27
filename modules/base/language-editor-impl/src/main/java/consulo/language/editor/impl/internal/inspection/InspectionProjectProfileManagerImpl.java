/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

import consulo.annotation.component.ServiceImpl;
import consulo.component.persist.MainConfigurationStateSplitter;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionProfileWrapper;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.language.editor.inspection.scheme.event.ProfileChangeAdapter;
import consulo.language.editor.packageDependency.DependencyValidationManager;
import consulo.language.editor.scope.NamedScopeManager;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.collection.ArrayUtil;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import consulo.util.xml.serializer.XmlSerializer;
import consulo.util.xml.serializer.annotation.OptionTag;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author anna
 * @since 2005-11-30
 */
@State(
    name = "InspectionProjectProfileManager",
    storages = @Storage(
        file = StoragePathMacros.PROJECT_CONFIG_DIR + "/inspectionProfiles/",
        stateSplitter = InspectionProjectProfileManagerImpl.ProfileStateSplitter.class
    )
)
@Singleton
@ServiceImpl
public class InspectionProjectProfileManagerImpl implements InspectionProjectProfileManager, PersistentStateComponent<Element>, Disposable {
    private static final Logger LOG = Logger.getInstance(InspectionProjectProfileManagerImpl.class);

    private static final String PROFILE = "profile";
    private static final String VERSION = "1.0";
    private static final String PROJECT_DEFAULT_PROFILE_NAME = "Project Default";

    private final Project myProject;
    private final InspectionProfileManager myApplicationProfileManager;
    private final DependencyValidationManager myScopesHolder;
    private final NamedScopeManager myLocalScopesHolder;
    private final SeverityRegistrarImpl mySeverityRegistrar;
    private final ProfileChangeAdapter myListenerPublisher;

    private final Map<String, InspectionProfile> myProfiles = new HashMap<>();
    private final Map<String, InspectionProfileWrapper> myName2Profile = new ConcurrentHashMap<>();

    private @Nullable String myProjectProfile;

    /**
     * Written into the state, its name is the name of the option.
     */
    public boolean USE_PROJECT_PROFILE = true;

    @Inject
    public InspectionProjectProfileManagerImpl(
        Project project,
        InspectionProfileManager applicationProfileManager,
        DependencyValidationManager scopesHolder,
        NamedScopeManager localScopesHolder
    ) {
        myProject = project;
        myApplicationProfileManager = applicationProfileManager;
        myScopesHolder = scopesHolder;
        myLocalScopesHolder = localScopesHolder;
        mySeverityRegistrar = new SeverityRegistrarImpl(project.getMessageBus());
        myListenerPublisher = project.getMessageBus().syncPublisher(ProfileChangeAdapter.class);
    }

    public static InspectionProjectProfileManagerImpl getInstanceImpl(Project project) {
        return (InspectionProjectProfileManagerImpl) InspectionProjectProfileManager.getInstance(project);
    }

    @Override
    public Project getProject() {
        return myProject;
    }

    @Override
    public synchronized InspectionProfile getInspectionProfile() {
        if (!USE_PROJECT_PROFILE) {
            return myApplicationProfileManager.getRootProfile();
        }
        if (myProjectProfile == null || myProfiles.isEmpty()) {
            setProjectProfile(PROJECT_DEFAULT_PROFILE_NAME);
            InspectionProfileImpl profile = (InspectionProfileImpl) myApplicationProfileManager.createProfile();
            profile.copyFrom(myApplicationProfileManager.getRootProfile());
            profile.setProjectLevel(true);
            profile.setName(PROJECT_DEFAULT_PROFILE_NAME);
            myProfiles.put(PROJECT_DEFAULT_PROFILE_NAME, profile);
        }
        else if (!myProfiles.containsKey(myProjectProfile)) {
            setProjectProfile(myProfiles.keySet().iterator().next());
        }
        InspectionProfileImpl profile = (InspectionProfileImpl) myProfiles.get(myProjectProfile);
        profile.setProfileManager(this);
        return profile;
    }

    @Override
    public InspectionProfileImpl getCurrentProfile() {
        return (InspectionProfileImpl) getInspectionProfile();
    }

    @Override
    @OptionTag("PROJECT_PROFILE")
    public synchronized @Nullable String getProjectProfile() {
        return myProjectProfile;
    }

    @Override
    public synchronized void setProjectProfile(@Nullable String projectProfile) {
        if (Objects.equals(projectProfile, myProjectProfile)) {
            return;
        }

        String oldProfile = myProjectProfile;
        myProjectProfile = projectProfile;
        USE_PROJECT_PROFILE = projectProfile != null;
        if (oldProfile != null) {
            myListenerPublisher.profileActivated(getProfile(oldProfile), projectProfile != null ? getProfile(projectProfile) : null);
        }
    }

    @Override
    public synchronized Collection<InspectionProfile> getProfiles() {
        getInspectionProfile();
        return List.copyOf(myProfiles.values());
    }

    @Override
    public synchronized InspectionProfile getProfile(String name, boolean returnRootProfileIfNamedIsAbsent) {
        InspectionProfile profile = myProfiles.get(name);
        return profile != null ? profile : myApplicationProfileManager.getProfile(name, returnRootProfileIfNamedIsAbsent);
    }

    @Override
    public synchronized String[] getAvailableProfileNames() {
        return ArrayUtil.toStringArray(myProfiles.keySet());
    }

    @Override
    public void updateProfile(InspectionProfile profile) {
        synchronized (this) {
            myProfiles.put(profile.getName(), profile);
            myListenerPublisher.profileChanged(profile);
        }
        initProfileWrapper(profile);
    }

    @Override
    public void deleteProfile(String name) {
        synchronized (this) {
            myProfiles.remove(name);
        }
        InspectionProfileWrapper profileWrapper = myName2Profile.remove(name);
        if (profileWrapper != null) {
            profileWrapper.cleanup(myProject);
        }
    }

    @Override
    public NamedScopesHolder getScopesManager() {
        return myScopesHolder;
    }

    @Override
    public SeverityRegistrarImpl getSeverityRegistrar() {
        return mySeverityRegistrar;
    }

    @Override
    public SeverityRegistrarImpl getOwnSeverityRegistrar() {
        return mySeverityRegistrar;
    }

    public boolean isProfileLoaded() {
        return myName2Profile.containsKey(getInspectionProfile().getName());
    }

    public synchronized InspectionProfileWrapper getProfileWrapper() {
        InspectionProfile profile = getInspectionProfile();
        String profileName = profile.getName();
        if (!myName2Profile.containsKey(profileName)) {
            initProfileWrapper(profile);
        }
        return myName2Profile.get(profileName);
    }

    public @Nullable InspectionProfileWrapper getProfileWrapper(String profileName) {
        return myName2Profile.get(profileName);
    }

    public void initProfileWrapper(InspectionProfile profile) {
        myName2Profile.put(profile.getName(), new InspectionProfileWrapper(profile));
    }

    @Override
    public void afterLoad(boolean first) {
        Set<InspectionProfile> profiles = new HashSet<>();
        profiles.add(getInspectionProfile());
        profiles.addAll(getProfiles());
        profiles.addAll(myApplicationProfileManager.getProfiles());

        for (InspectionProfile profile : profiles) {
            initProfileWrapper(profile);
        }

        NamedScopesHolder.ScopeListener scopeListener = () -> {
            for (InspectionProfile profile : getProfiles()) {
                profile.scopesChanged();
            }
        };
        myScopesHolder.addScopeListener(scopeListener, myProject);
        myLocalScopesHolder.addScopeListener(scopeListener, myProject);
    }

    @Override
    public synchronized Element getState() {
        Element state = new Element("settings");

        String[] profileNames = getAvailableProfileNames();
        Arrays.sort(profileNames);
        for (String profileName : profileNames) {
            Element profileElement = new Element(PROFILE);
            ((InspectionProfileImpl) myProfiles.get(profileName)).writeExternal(profileElement);

            boolean hasSettings = profileNames.length > 1
                || isOtherProfileUsed()
                || profileElement.getChildren().stream().anyMatch(child -> !child.getName().equals("option"));
            if (hasSettings) {
                state.addContent(profileElement);
            }
        }

        if (!state.getChildren().isEmpty() || isOtherProfileUsed()) {
            XmlSerializer.serializeInto(this, state);
            state.addContent(new Element("version").setAttribute("value", VERSION));
        }

        try {
            mySeverityRegistrar.writeExternal(state);
        }
        catch (WriteExternalException e) {
            LOG.error(e);
        }
        return state;
    }

    @Override
    public synchronized void loadState(Element state) {
        try {
            mySeverityRegistrar.readExternal(state);
        }
        catch (InvalidDataException e) {
            LOG.error(e);
        }

        myProfiles.clear();
        XmlSerializer.deserializeInto(this, state);
        for (Element profileElement : state.getChildren(PROFILE)) {
            InspectionProfileImpl profile = (InspectionProfileImpl) myApplicationProfileManager.createProfile();
            profile.setProfileManager(this);
            try {
                profile.readExternal(profileElement);
            }
            catch (InvalidDataException e) {
                LOG.error(e);
            }
            profile.setProjectLevel(true);
            myProfiles.put(profile.getName(), profile);
        }

        Element version = state.getChild("version");
        if ((version == null || !VERSION.equals(version.getAttributeValue("value"))) && usesProjectLevelSettings(state)
            && myProjectProfile != null) {
            getCurrentProfile().convert(state, myProject);
        }
    }

    /**
     * An option of the versions before {@link #VERSION}.
     */
    private static boolean usesProjectLevelSettings(Element state) {
        for (Element option : state.getChildren("option")) {
            if ("USE_PROJECT_LEVEL_SETTINGS".equals(option.getAttributeValue("name"))) {
                return Boolean.parseBoolean(option.getAttributeValue("value"));
            }
        }
        return true;
    }

    private boolean isOtherProfileUsed() {
        return myProjectProfile != null && !myProjectProfile.equals(PROJECT_DEFAULT_PROFILE_NAME);
    }

    @Override
    public void dispose() {
        for (InspectionProfileWrapper wrapper : myName2Profile.values()) {
            wrapper.cleanup(myProject);
        }
    }

    public static class ProfileStateSplitter extends MainConfigurationStateSplitter {
        @Override
        protected String getSubStateFileName(Element element) {
            for (Element option : element.getChildren("option")) {
                if (option.getAttributeValue("name").equals("myName")) {
                    return option.getAttributeValue("value");
                }
            }
            throw new IllegalStateException();
        }

        @Override
        protected String getComponentStateFileName() {
            return "profiles_settings";
        }

        @Override
        protected String getSubStateTagName() {
            return PROFILE;
        }
    }
}
