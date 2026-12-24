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
package consulo.language.editor.inspection.scheme;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.application.SideEffectGuard;
import consulo.component.persist.StoragePathMacros;
import consulo.content.scope.NamedScope;
import consulo.disposer.Disposable;
import consulo.disposer.util.DisposerUtil;
import consulo.language.editor.inspection.scheme.event.ProfileChangeAdapter;
import consulo.language.editor.rawHighlight.SeverityProvider;
import consulo.logging.Logger;
import consulo.util.collection.Lists;
import org.jdom.JDOMException;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

/**
 * @author anna
 * @since 2005-11-29
 */
@ServiceAPI(ComponentScope.APPLICATION)
public abstract class InspectionProfileManager extends ApplicationProfileManager implements SeverityProvider {
  public static final String INSPECTION_DIR = "inspection";
  public static final String FILE_SPEC = StoragePathMacros.ROOT_CONFIG + '/' + INSPECTION_DIR;

  private final List<ProfileChangeAdapter> myProfileChangeAdapters = Lists.newLockFreeCopyOnWriteList();

  protected static final Logger LOG = Logger.getInstance(InspectionProfileManager.class);

  @Deprecated
  public static InspectionProfileManager getInstance() {
    return Application.get().getInstance(InspectionProfileManager.class);
  }

  public InspectionProfileManager() {
  }

  
  public abstract Collection<InspectionProfile> getProfiles();

  @Override
  public void addProfileChangeListener(ProfileChangeAdapter listener) {
    myProfileChangeAdapters.add(listener);
  }

  @Override
  public void addProfileChangeListener(ProfileChangeAdapter listener, Disposable parentDisposable) {
    DisposerUtil.add(listener, myProfileChangeAdapters, parentDisposable);
  }

  @Override
  public void removeProfileChangeListener(ProfileChangeAdapter listener) {
    myProfileChangeAdapters.remove(listener);
  }

  @Override
  public void fireProfileChanged(Profile profile) {
    SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.SETTINGS);
    if (profile instanceof ProfileEx) {
      ((ProfileEx)profile).profileChanged();
    }
    for (ProfileChangeAdapter adapter : myProfileChangeAdapters) {
      adapter.profileChanged(profile);
    }
  }

  @Override
  public void fireProfileChanged(Profile oldProfile, Profile profile, NamedScope scope) {
    SideEffectGuard.checkSideEffectAllowed(SideEffectGuard.EffectType.SETTINGS);
    for (ProfileChangeAdapter adapter : myProfileChangeAdapters) {
      adapter.profileActivated(oldProfile, profile);
    }
  }

  @Override
  public Profile getProfile(String name) {
    return getProfile(name, true);
  }
}
