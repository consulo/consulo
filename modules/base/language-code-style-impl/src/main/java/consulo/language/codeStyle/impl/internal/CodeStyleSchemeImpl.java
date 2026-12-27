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
package consulo.language.codeStyle.impl.internal;

import consulo.component.persist.scheme.ExternalInfo;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.CodeStyleSchemes;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.LoadedSchemeState;
import org.jspecify.annotations.Nullable;

public class CodeStyleSchemeImpl implements CodeStyleScheme, ExternalizableScheme {

  private String myName;
  private final boolean myIsDefault;
  private final Object myLock = new Object();
  private @Nullable CodeStyleSchemes mySchemes;
  private @Nullable CodeStyleSchemeState myState;
  private final LoadedSchemeState myLoadedState = new LoadedSchemeState();
  private @Nullable String myParentSchemeName;
  private volatile @Nullable CodeStyleSettings myCodeStyleSettings;
  private final ExternalInfo myExternalInfo = new ExternalInfo();

  public CodeStyleSchemeImpl(String name, @Nullable String parentSchemeName, CodeStyleSchemeState state, CodeStyleSchemes schemes) {
    myName = name;
    myState = state;
    myIsDefault = CodeStyleScheme.DEFAULT_SCHEME_NAME.equals(name);
    // the default scheme can be changed too, the state is what differs from the defaults
    myParentSchemeName = CodeStyleScheme.DEFAULT_SCHEME_NAME.equals(parentSchemeName) ? null : parentSchemeName;
    mySchemes = schemes;
  }

  public CodeStyleSchemeImpl(String name, boolean isDefault, @Nullable CodeStyleScheme parentScheme){
    myName = name;
    myIsDefault = isDefault;
    myCodeStyleSettings = createSettings(parentScheme);
  }

  public void init() {
    getCodeStyleSettings();
  }

  private static CodeStyleSettings createSettings(@Nullable CodeStyleScheme parentScheme) {
    CodeStyleSettings settings;
    if (parentScheme == null) {
      settings = new CodeStyleSettings();
    }
    else {
      CodeStyleSettings parentSettings = parentScheme.getCodeStyleSettings();
      settings = parentSettings.clone();
      while (parentSettings.getParentSettings() != null) {
        parentSettings = parentSettings.getParentSettings();
      }
      settings.setParentSettings(parentSettings);
    }
    return settings;
  }

  @Override
  public CodeStyleSettings getCodeStyleSettings(){
    CodeStyleSettings settings = myCodeStyleSettings;
    if (settings != null) {
      return settings;
    }

    synchronized (myLock) {
      settings = myCodeStyleSettings;
      if (settings != null) {
        return settings;
      }

      String parentSchemeName = myParentSchemeName;
      CodeStyleSchemes schemes = mySchemes;
      myParentSchemeName = null;
      CodeStyleScheme parentScheme = parentSchemeName == null || schemes == null ? null : schemes.findSchemeByName(parentSchemeName);
      settings = createSettings(parentScheme);
      if (myState != null) {
        myLoadedState.load(settings, myState);
      }
      myCodeStyleSettings = settings;
      myState = null;
      mySchemes = null;
      return settings;
    }
  }

  public void setCodeStyleSettings(CodeStyleSettings codeStyleSettings){
    synchronized (myLock) {
      myCodeStyleSettings = codeStyleSettings;
      myState = null;
      myParentSchemeName = null;
      mySchemes = null;
    }
  }

  @Override
  
  public String getName(){
    return myName;
  }

  @Override
  public boolean isDefault(){
    return myIsDefault;
  }

  public String toString(){
    return getName();
  }

  public static CodeStyleSchemeImpl readScheme(CodeStyleSchemeState state, CodeStyleSchemes schemes) {
    return new CodeStyleSchemeImpl(state.name, state.parent, state, schemes);
  }

  public CodeStyleSchemeState getState() {
    CodeStyleSchemeState state = myLoadedState.getState(getCodeStyleSettings());
    state.name = getName();
    return state;
  }

  @Override
  public void setName(String name) {
    myName = name;
  }

  @Override
  
  public ExternalInfo getExternalInfo() {
    return myExternalInfo;
  }
}
