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
package consulo.colorScheme.impl.internal;

import consulo.colorScheme.EditorColorKey;
import consulo.colorScheme.EditorColorsManager;
import consulo.colorScheme.EditorColorsScheme;
import consulo.colorScheme.TextAttributesKey;
import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.internal.FontPreferencesManager;
import consulo.component.persist.scheme.ExternalInfo;
import consulo.component.persist.scheme.ExternalizableScheme;
import consulo.ui.color.ColorValue;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;

/**
 * @author Yura Cangea
 */
public class EditorColorsSchemeImpl extends AbstractColorsScheme implements ExternalizableScheme {
  private final ExternalInfo myExternalInfo = new ExternalInfo();
  /**
   * The scheme as it was read, till it is written for the first time.
   */
  private volatile @Nullable ColorSchemeState myReadState;

  public EditorColorsSchemeImpl(EditorColorsScheme parentScheme,
                                EditorColorsManager editorColorsManager,
                                FontPreferencesManager fontPreferencesManager) {
    super(parentScheme, editorColorsManager, fontPreferencesManager);
  }

  @Override
  public void setAttributes(TextAttributesKey key, TextAttributes attributes) {
    if (attributes != getAttributes(key)) {
      myAttributesMap.put(key, attributes);
    }
  }

  @Override
  public void setColor(EditorColorKey key, @Nullable ColorValue color) {
    if (!Objects.equals(color, getColor(key))) {
      myColorsMap.put(key, color);
    }
  }

  @Override
  public TextAttributes getAttributes(@Nullable TextAttributesKey key) {
    if (key != null) {
      if (isDefinedHere(key)) {
        return myAttributesMap.get(key);
      }
      TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
      if (fallbackKey != null && !isTakenFromParent(key)) {
        TextAttributes attributes = getAttributes(fallbackKey);
        if (attributes != null) {
          return attributes;
        }
      }
    }
    return myParentScheme.getAttributes(key);
  }

  /**
   * @return whether the parent scheme has a value for the key itself, a fallback which is defined here does not matter then
   */
  private boolean isTakenFromParent(TextAttributesKey key) {
    return !myAttributesMap.containsKey(key)
      && (!(myParentScheme instanceof AbstractColorsScheme parentScheme) || parentScheme.findDefiningKey(key) == key);
  }

  @Override
  protected @Nullable TextAttributesKey findDefiningKey(TextAttributesKey key) {
    if (isDefinedHere(key) || isTakenFromParent(key)) {
      return key;
    }
    TextAttributesKey fallbackKey = key.getFallbackAttributeKey();
    return fallbackKey == null ? null : findDefiningKey(fallbackKey);
  }

  /**
   * @return a scheme as it was saved
   */
  public static EditorColorsSchemeImpl read(ColorSchemeState state,
                                     EditorColorsManager editorColorsManager,
                                     FontPreferencesManager fontPreferencesManager) {
    EditorColorsSchemeImpl scheme = new EditorColorsSchemeImpl(null, editorColorsManager, fontPreferencesManager);
    Map<String, EditorColorsScheme> bundledSchemes = editorColorsManager.getBundledSchemes();
    EditorColorsScheme parentScheme = state.parent == null ? null : bundledSchemes.get(state.parent);
    if (parentScheme == null) {
      parentScheme = bundledSchemes.get(DEFAULT_SCHEME_NAME);
    }
    scheme.readState(state, (AbstractColorsScheme)parentScheme);
    return scheme;
  }

  /**
   * @return whether something is changed in comparison with the parent scheme
   */
  public boolean differsFrom(DefaultColorsScheme scheme) {
    return myParentScheme != scheme || !writeState().equals(scheme.createEditableCopy().writeState());
  }

  /**
   * What would be written for the scheme now is not a change.
   */
  void markRead() {
    myReadState = writeState();
  }

  /**
   * From now on it is the content of the file which counts.
   */
  void forgetReadState() {
    myReadState = null;
  }

  boolean isUnchangedSinceRead() {
    ColorSchemeState readState = myReadState;
    return readState != null && readState.equals(writeState());
  }

  @Override
  public @Nullable ColorValue getColor(EditorColorKey key) {
    if (myColorsMap.containsKey(key)) {
      return myColorsMap.get(key);
    }
    if (key != null && key.getFallbackColorKey() != null && findSchemeDefiningColor(key) == null) {
      ColorValue color = getFallbackColor(key);
      if (color != null) {
        return color;
      }
    }
    return myParentScheme.getColor(key);
  }

  @Override
  public EditorColorsScheme clone() {
    EditorColorsSchemeImpl newScheme = new EditorColorsSchemeImpl(myParentScheme, myEditorColorsManager, myFontPreferencesManager);
    copyTo(newScheme);
    newScheme.setName(getName());
    return newScheme;
  }

  @Override
  
  public ExternalInfo getExternalInfo() {
    return myExternalInfo;
  }
}
