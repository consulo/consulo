/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
import consulo.application.SideEffectGuard;
import consulo.application.impl.internal.IdeaModalityState;
import consulo.colorScheme.TextAttributesKey;
import consulo.component.persist.*;
import consulo.component.persist.scheme.BaseSchemeProcessor;
import consulo.component.persist.scheme.SchemeManager;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.disposer.Disposable;
import consulo.disposer.util.DisposerUtil;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileConvertor;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionToolRegistrar;
import consulo.language.editor.impl.internal.rawHighlight.SeverityRegistrarImpl;
import consulo.language.editor.inspection.InspectionsBundle;
import consulo.language.editor.inspection.localize.InspectionLocalize;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.event.ProfileChangeAdapter;
import consulo.language.editor.internal.InspectionCacheService;
import consulo.language.editor.rawHighlight.HighlightDisplayLevel;
import consulo.language.editor.rawHighlight.HighlightInfoType;
import consulo.language.editor.rawHighlight.SeveritiesProvider;
import consulo.language.editor.rawHighlight.SeverityProvider;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.ui.ex.awt.Messages;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.Lists;
import consulo.util.lang.Comparing;
import consulo.util.xml.serializer.InvalidDataException;
import consulo.util.xml.serializer.WriteExternalException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;
import org.jdom.JDOMException;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.List;

@Singleton
@State(
    name = "InspectionProfileManager",
    storages = {
        @Storage(file = StoragePathMacros.APP_CONFIG + "/editor.xml"),
        @Storage(file = StoragePathMacros.APP_CONFIG + "/other.xml", deprecated = true)
    },
    additionalExportFile = InspectionProfileManager.FILE_SPEC
)
@ServiceImpl
public class InspectionProfileManagerImpl extends InspectionProfileManager implements PersistentStateComponent<Element> {
    private static final String PROFILE_NAME = "profile_name";

    private final InspectionCacheService myCacheService;
    private final SchemeManager<InspectionProfile, InspectionProfileImpl> mySchemeManager;
    private final SeverityRegistrarImpl mySeverityRegistrar;
    private final List<ProfileChangeAdapter> myProfileChangeListeners = Lists.newLockFreeCopyOnWriteList();

    protected static final Logger LOG = Logger.getInstance(InspectionProfileManagerImpl.class);

    public static InspectionProfileManagerImpl getInstanceImpl() {
        return (InspectionProfileManagerImpl)Application.get().getInstance(InspectionProfileManager.class);
    }

    @Inject
    public InspectionProfileManagerImpl(
        Application application,
        InspectionCacheService cacheService,
        SchemeManagerFactory schemeManagerFactory
    ) {
        myCacheService = cacheService;
        registerProvidedSeverities();

        mySchemeManager =
            schemeManagerFactory.createSchemeManager(FILE_SPEC, new BaseSchemeProcessor<InspectionProfile, InspectionProfileImpl>() {
                
                @Override
                public InspectionProfileImpl readScheme(Element element) {
                    InspectionProfileImpl profile = new InspectionProfileImpl(
                        element.getAttributeValue(PROFILE_NAME, "unnamed"),
                        InspectionToolRegistrar.fromService(myCacheService),
                        InspectionProfileManagerImpl.this
                    );
                    try {
                        profile.readExternal(element);
                    }
                    catch (Exception e) {
                        LOG.error(e);
                        Application.get().invokeLater(
                            () -> Messages.showErrorDialog(
                                InspectionsBundle.message("inspection.error.loading.message", 0, profile.getName()),
                                InspectionLocalize.inspectionErrorsOccurredDialogTitle().get()
                            ),
                            IdeaModalityState.nonModal()
                        );
                    }
                    return profile;
                }

                
                @Override
                public State getState(InspectionProfileImpl scheme) {
                    return scheme.isProjectLevel() ? State.NON_PERSISTENT : (scheme.wasInitialized() ? State.POSSIBLY_CHANGED : State.UNCHANGED);
                }

                @Override
                public Element writeScheme(InspectionProfileImpl scheme) {
                    Element root = new Element("inspections");
                    root.setAttribute(PROFILE_NAME, scheme.getName());
                    scheme.serializeInto(root, false);
                    return root;
                }

                @Override
                public void onSchemeAdded(InspectionProfileImpl scheme) {
                    updateProfileImpl(scheme);
                    fireProfileChanged(scheme);
                }

                @Override
                public void onSchemeDeleted(InspectionProfileImpl scheme) {
                }

                @Override
                public void onCurrentSchemeChanged(InspectionProfileImpl oldCurrentScheme) {
                    InspectionProfile current = mySchemeManager.getCurrentScheme();
                    if (current != null) {
                        fireProfileActivated(oldCurrentScheme, current);
                    }
                }

                
                @Override
                public String getName(InspectionProfile immutableElement) {
                    return immutableElement.getName();
                }
            }, RoamingType.DEFAULT);
        mySeverityRegistrar = new SeverityRegistrarImpl(application.getMessageBus());
    }

    
    private InspectionProfileImpl createSampleProfile() {
        return new InspectionProfileImpl("Default", InspectionToolRegistrar.fromService(myCacheService), this, false);
    }

    public static void registerProvidedSeverities() {
        SeveritiesProvider.EP_NAME.forEachExtensionSafe(provider -> {
            for (HighlightInfoType t : provider.getSeveritiesHighlightInfoTypes()) {
                HighlightSeverity highlightSeverity = t.getSeverity(null);
                SeverityRegistrarImpl.registerStandard(t, highlightSeverity);
                TextAttributesKey attributesKey = t.getAttributesKey();
                Image icon = t instanceof HighlightInfoType.Iconable iconable ? iconable.getIcon() : null;
                HighlightDisplayLevel.registerSeverity(highlightSeverity, attributesKey, icon);
            }
        });
    }

    @Override
    
    public Collection<InspectionProfile> getProfiles() {
        return mySchemeManager.getAllSchemes();
    }

    @Override
    public void afterLoad(boolean first) {
        mySchemeManager.loadSchemes();
        Collection<InspectionProfile> profiles = mySchemeManager.getAllSchemes();
        if (profiles.isEmpty()) {
            createDefaultProfile();
        }
        else {
            for (InspectionProfile profile : profiles) {
                addProfile(profile);
            }
        }
    }

    private void createDefaultProfile() {
        InspectionProfileImpl defaultProfile = (InspectionProfileImpl)createProfile();
        defaultProfile.setBaseProfile(InspectionProfileImpl.getDefaultProfile(InspectionToolRegistrar.fromService(myCacheService), this));
        addProfile(defaultProfile);
    }

    @Override
    public void updateProfile(InspectionProfile profile) {
        mySchemeManager.addNewScheme(profile, true);
        updateProfileImpl(profile);
    }

    private static void updateProfileImpl(InspectionProfile profile) {
        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            InspectionProjectProfileManagerImpl.getInstanceImpl(project).initProfileWrapper(profile);
        }
    }

    
    @Override
    public SeverityRegistrarImpl getSeverityRegistrar() {
        return mySeverityRegistrar;
    }

    
    @Override
    public SeverityRegistrarImpl getOwnSeverityRegistrar() {
        return mySeverityRegistrar;
    }

    @Override
    public @Nullable Element getState() {
        Element state = new Element("state");
        try {
            mySeverityRegistrar.writeExternal(state);
        }
        catch (WriteExternalException e) {
            throw new RuntimeException(e);
        }
        return state;
    }

    @Override
    public void loadState(Element state) {
        try {
            mySeverityRegistrar.readExternal(state);
        }
        catch (InvalidDataException e) {
            throw new RuntimeException(e);
        }
    }

    public InspectionProfileConvertor getConverter() {
        return new InspectionProfileConvertor(this);
    }

    @Override
    public InspectionProfile createProfile() {
        return createSampleProfile();
    }

    @Override
    public void setRootProfile(String rootProfile) {
        InspectionProfile current = mySchemeManager.getCurrentScheme();
        if (current != null && !Comparing.strEqual(rootProfile, current.getName())) {
            fireProfileActivated(current, getProfile(rootProfile));
        }
        mySchemeManager.setCurrentSchemeName(rootProfile);
    }

    @Override
    public InspectionProfile getProfile(String name, boolean returnRootProfileIfNamedIsAbsent) {
        InspectionProfile found = mySchemeManager.findSchemeByName(name);
        if (found != null) {
            return found;
        }
        //profile was deleted
        if (returnRootProfileIfNamedIsAbsent) {
            return getRootProfile();
        }
        return null;
    }

    
    @Override
    public InspectionProfile getRootProfile() {
        InspectionProfile current = mySchemeManager.getCurrentScheme();
        if (current != null) {
            return current;
        }
        Collection<InspectionProfile> profiles = getProfiles();
        if (profiles.isEmpty()) {
            return createSampleProfile();
        }
        return profiles.iterator().next();
    }

    @Override
    public void deleteProfile(String profile) {
        InspectionProfile found = mySchemeManager.findSchemeByName(profile);
        if (found != null) {
            mySchemeManager.removeScheme(found);
        }
    }

    @Override
    public void addProfile(InspectionProfile profile) {
        mySchemeManager.addNewScheme(profile, true);
    }

    @Override
    public String[] getAvailableProfileNames() {
        return ArrayUtil.toStringArray(mySchemeManager.getAllSchemeNames());
    }

    @Override
    public void addProfileChangeListener(ProfileChangeAdapter listener) {
        myProfileChangeListeners.add(listener);
    }

    @Override
    public void addProfileChangeListener(ProfileChangeAdapter listener, Disposable parentDisposable) {
        DisposerUtil.add(listener, myProfileChangeListeners, parentDisposable);
    }

    @Override
    public void removeProfileChangeListener(ProfileChangeAdapter listener) {
        myProfileChangeListeners.remove(listener);
    }

    @Override
    public void fireProfileChanged(InspectionProfile profile) {
        SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.SETTINGS);
        if (profile instanceof InspectionProfileImpl profileImpl) {
            profileImpl.profileChanged();
        }
        for (ProfileChangeAdapter listener : myProfileChangeListeners) {
            listener.profileChanged(profile);
        }
    }

    private void fireProfileActivated(InspectionProfile oldProfile, InspectionProfile profile) {
        SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.SETTINGS);
        for (ProfileChangeAdapter listener : myProfileChangeListeners) {
            listener.profileActivated(oldProfile, profile);
        }
    }
}
