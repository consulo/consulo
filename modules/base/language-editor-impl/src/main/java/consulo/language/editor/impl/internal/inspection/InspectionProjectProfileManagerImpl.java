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
import consulo.application.Application;
import consulo.component.persist.MainConfigurationStateSplitter;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.StateJsonSerializer;
import consulo.component.persist.Storage;
import consulo.component.persist.StoragePathMacros;
import consulo.content.scope.NamedScopesHolder;
import consulo.disposer.Disposable;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.inspection.state.InspectionProfileState;
import consulo.language.editor.impl.internal.inspection.state.InspectionXml;
import consulo.language.editor.impl.internal.inspection.state.ProjectInspectionState;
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
import consulo.project.ProjectType;
import consulo.util.collection.ArrayUtil;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Attribute;
import org.jdom.Element;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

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

    /**
     * In the element of a profile or of the state: its content is written as JSON. An element without it is of an older version and
     * stays as it is.
     */
    private static final String JSON = "json";
    private static final String NAME = "name";

    private final Project myProject;
    private final InspectionProfileManager myApplicationProfileManager;
    private final DependencyValidationManager myScopesHolder;
    private final NamedScopeManager myLocalScopesHolder;
    private final SeverityRegistrarImpl mySeverityRegistrar;
    private final ProfileChangeAdapter myListenerPublisher;

    private final Map<String, InspectionProfile> myProfiles = new HashMap<>();
    private final Map<String, InspectionProfileWrapper> myName2Profile = new ConcurrentHashMap<>();

    private @Nullable String myProjectProfile;
    private boolean myUseProjectProfile = true;

    /**
     * Profiles and the rest of the state as they were in the files.
     */
    private final Map<String, ReadElement<InspectionProfileState>> myReadProfiles = new HashMap<>();
    private @Nullable ReadElement<ProjectInspectionState> myReadProject;

    /**
     * @param element {@code null} if there is no file: the profile is the one of the application, and nobody changed it
     */
    private record ReadElement<S>(S state, @Nullable Element element) {
    }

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
        if (!myUseProjectProfile) {
            return myApplicationProfileManager.getRootProfile();
        }
        if (myProjectProfile == null) {
            setProjectProfile(ProjectInspectionState.DEFAULT_PROFILE);
        }
        InspectionProfileImpl profile = (InspectionProfileImpl) myProfiles.get(myProjectProfile);
        if (profile == null) {
            // the choice stays: it may be about a file somebody forgot to share
            profile = myProfiles.isEmpty() ? createDefaultProfile() : (InspectionProfileImpl) new TreeMap<>(myProfiles).firstEntry().getValue();
        }
        profile.setProfileManager(this);
        return profile;
    }

    private InspectionProfileImpl createDefaultProfile() {
        InspectionProfileImpl profile = (InspectionProfileImpl) myApplicationProfileManager.createProfile();
        profile.copyFrom(myApplicationProfileManager.getRootProfile());
        profile.setProjectLevel(true);
        profile.setName(ProjectInspectionState.DEFAULT_PROFILE);
        InspectionProfileState state = profile.writeState();
        profile.readState(state);
        myProfiles.put(profile.getName(), profile);
        myReadProfiles.put(profile.getName(), new ReadElement<>(state, null));
        return profile;
    }

    @Override
    public InspectionProfileImpl getCurrentProfile() {
        return (InspectionProfileImpl) getInspectionProfile();
    }

    @Override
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
        myUseProjectProfile = projectProfile != null;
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
        try {
            StateJsonSerializer serializer = Application.get().getInstance(StateJsonSerializer.class);
            writeProject(state, serializer);
            for (InspectionProfile profile : new TreeMap<>(myProfiles).values()) {
                writeProfile((InspectionProfileImpl) profile, state, serializer);
            }
        }
        catch (IOException e) {
            LOG.error(e);
        }
        return state;
    }

    /**
     * @param state its attributes and children, but the profiles, are the settings of the project
     */
    private void writeProject(Element state, StateJsonSerializer serializer) throws IOException {
        ProjectInspectionState project = new ProjectInspectionState();
        project.profile = Objects.requireNonNullElse(myProjectProfile, ProjectInspectionState.DEFAULT_PROFILE);
        project.useProjectProfile = myUseProjectProfile;
        mySeverityRegistrar.writeState(project);

        ReadElement<ProjectInspectionState> read = myReadProject;
        if (read != null && isSame(read.state(), project, serializer)) {
            for (Attribute attribute : read.element().getAttributes()) {
                state.setAttribute(attribute.clone());
            }
            for (Element child : read.element().getChildren()) {
                state.addContent(child.clone());
            }
        }
        else {
            if (!isSame(new ProjectInspectionState(), project, serializer)) {
                writeJson(state, project, serializer);
            }
            // also when it is as it was once more, there is another file now
            myReadProject = null;
        }
    }

    private void writeProfile(InspectionProfileImpl profile, Element state, StateJsonSerializer serializer) throws IOException {
        InspectionProfileState profileState = profile.writeState();
        ReadElement<InspectionProfileState> read = myReadProfiles.get(profile.getName());
        // beside other profiles it needs a file, else one of them is used on the next open
        if (read != null && read.state().equals(profileState) && (read.element() != null || myProfiles.size() == 1)) {
            if (read.element() != null) {
                state.addContent(read.element().clone());
            }
            return;
        }
        // also when it is as it was once more, there is another file now
        myReadProfiles.remove(profile.getName());
        // it is made again when there is no other, of the one of the application
        if (profileState.isEmpty()
            && myProfiles.size() == 1
            && profile.getName().equals(ProjectInspectionState.DEFAULT_PROFILE)
            && ((InspectionProfileImpl) myApplicationProfileManager.getRootProfile()).writeState().isEmpty()) {
            return;
        }
        Element element = new Element(InspectionXml.PROFILE).setAttribute(NAME, profile.getName());
        if (writeJson(element, profileState, serializer)) {
            state.addContent(element);
        }
    }

    private boolean writeJson(Element element, Object state, StateJsonSerializer serializer) throws IOException {
        // the settings of all other projects are in one xml file, new projects do not get them from there
        if (myProject.getType() != ProjectType.REGULAR) {
            return false;
        }
        element.setAttribute(JSON, new String(serializer.serialize(state), StandardCharsets.UTF_8));
        return true;
    }

    private static boolean isSame(Object first, Object second, StateJsonSerializer serializer) throws IOException {
        return Objects.equals(serializer.readTree(serializer.serialize(first)), serializer.readTree(serializer.serialize(second)));
    }

    @Override
    public synchronized void loadState(Element state) {
        myProfiles.clear();
        myReadProfiles.clear();
        StateJsonSerializer serializer = Application.get().getInstance(StateJsonSerializer.class);

        // the levels of the profiles are looked up in the severities
        Element projectElement = state.clone();
        projectElement.removeChildren(InspectionXml.PROFILE);
        ProjectInspectionState project = readState(projectElement, ProjectInspectionState.class, InspectionXml::readProject, serializer);
        if (project == null) {
            project = new ProjectInspectionState();
            myReadProject = null;
        }
        else {
            if (!project.useProjectProfile) {
                project.profile = ProjectInspectionState.DEFAULT_PROFILE;
            }
            myReadProject = new ReadElement<>(project, projectElement);
        }
        mySeverityRegistrar.readState(project);
        myProjectProfile = project.useProjectProfile ? project.profile : null;
        myUseProjectProfile = project.useProjectProfile;

        for (Element profileElement : state.getChildren(InspectionXml.PROFILE)) {
            InspectionProfileState profileState =
                readState(profileElement, InspectionProfileState.class, InspectionXml::readProfile, serializer);
            if (profileState == null) {
                continue;
            }
            InspectionProfileImpl profile = (InspectionProfileImpl) myApplicationProfileManager.createProfile();
            profile.setProfileManager(this);
            profile.readState(profileState);
            profile.setProjectLevel(true);
            myProfiles.put(profile.getName(), profile);
            myReadProfiles.put(profile.getName(), new ReadElement<>(profileState, profileElement.clone()));
        }
    }

    private static <S> @Nullable S readState(
        Element element,
        Class<S> stateClass,
        Function<Element, S> xmlReader,
        StateJsonSerializer serializer
    ) {
        try {
            String json = element.getAttributeValue(JSON);
            return json == null ? xmlReader.apply(element) : serializer.deserialize(stateClass, json.getBytes(StandardCharsets.UTF_8));
        }
        catch (Exception e) {
            LOG.error("Cannot read inspection settings of the project", e);
            return null;
        }
    }

    @Override
    public void dispose() {
        for (InspectionProfileWrapper wrapper : myName2Profile.values()) {
            wrapper.cleanup(myProject);
        }
    }

    /**
     * One file for every profile, one for the rest of the state.
     */
    public static class ProfileStateSplitter extends MainConfigurationStateSplitter {
        @Override
        protected String getSubStateFileName(Element element) {
            String name = element.getAttributeValue(NAME);
            return name == null ? InspectionXml.readProfileName(element) : name;
        }

        @Override
        protected String getComponentStateFileName() {
            return "profiles_settings";
        }

        @Override
        protected String getSubStateTagName() {
            return InspectionXml.PROFILE;
        }

        @Override
        public byte @Nullable [] writeJson(Object component, Element subState, StateJsonSerializer serializer) {
            String json = subState.getAttributeValue(JSON);
            return json == null ? null : json.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public @Nullable Element readJson(Object component, byte[] content, StateJsonSerializer serializer) {
            try {
                Element element;
                // only a profile has a name
                if (serializer.readTree(content) instanceof Map<?, ?> tree && tree.get(NAME) instanceof String name) {
                    serializer.deserialize(InspectionProfileState.class, content);
                    element = new Element(InspectionXml.PROFILE).setAttribute(NAME, name);
                }
                else {
                    serializer.deserialize(ProjectInspectionState.class, content);
                    element = new Element("settings");
                }
                return element.setAttribute(JSON, new String(content, StandardCharsets.UTF_8));
            }
            catch (Exception e) {
                // the file stays as it is then
                LOG.warn(e);
                return null;
            }
        }
    }
}
