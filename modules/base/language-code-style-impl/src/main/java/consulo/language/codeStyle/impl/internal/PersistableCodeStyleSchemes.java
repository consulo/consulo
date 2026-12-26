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

import consulo.annotation.component.ServiceImpl;
import consulo.component.internal.JsonStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.internal.state.CodeStyleSchemesState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jdom.Element;

/**
 * @author Rustam Vishnyakov
 */
@Singleton
@State(name = "CodeStyleSchemeSettings", storages = @Storage("code.style.schemes.xml"), additionalExportFile = CodeStyleSchemesImpl.CODE_STYLES_DIR_PATH)
@ServiceImpl
public class PersistableCodeStyleSchemes extends CodeStyleSchemesImpl implements JsonStateComponent<CodeStyleSchemesState> {
  @Inject
  public PersistableCodeStyleSchemes(SchemeManagerFactory schemeManagerFactory) {
    super(schemeManagerFactory);
  }

  @Override
  public CodeStyleSchemesState getState() {
    CodeStyleScheme currentScheme = getCurrentScheme();
    CodeStyleSchemesState state = new CodeStyleSchemesState();
    state.currentScheme = currentScheme == null || currentScheme.isDefault() ? null : currentScheme.getName();
    return state;
  }

  @Override
  public void loadState(CodeStyleSchemesState state) {
    CodeStyleScheme current = state.currentScheme == null ? null : findSchemeByName(state.currentScheme);
    setCurrentScheme(current == null ? getDefaultScheme() : current);
  }

  @Override
  public CodeStyleSchemesState readXmlState(Element element) {
    return CodeStyleXml.readSchemes(element);
  }
}
