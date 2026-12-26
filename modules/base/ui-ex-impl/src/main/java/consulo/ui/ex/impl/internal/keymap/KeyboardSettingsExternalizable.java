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
package consulo.ui.ex.impl.internal.keymap;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.ApplicationManager;
import consulo.application.ui.wm.FocusableFrame;
import consulo.application.ui.wm.IdeFocusManager;
import consulo.application.util.registry.Registry;
import consulo.component.persist.PersistentStateComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.platform.Platform;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Singleton;

import java.awt.*;
import java.awt.im.InputContext;
import java.util.Locale;

/**
 * @author Denis Fokin
 */
@Singleton
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
@State(name = "KeyboardSettings", storages = @Storage("keyboard"))
public class KeyboardSettingsExternalizable implements PersistentStateComponent<KeyboardSettingsExternalizableState> {

  private static final String[] supportedNonEnglishLanguages = {"de", "fr", "it", "uk"};

  public static boolean isSupportedKeyboardLayout(Component component) {
    if (Registry.is("ide.keyboard.dvorak")) return true;
    if (Platform.current().os().isMac()) return false;
    String keyboardLayoutLanguage = getLanguageForComponent(component);
    for (String language : supportedNonEnglishLanguages) {
      if (language.equals(keyboardLayoutLanguage)) {
        return true;
      }
    }
    return false;
  }

  public static @Nullable String getLanguageForComponent(Component component) {
    Locale locale = getLocaleForComponent(component);
    return locale == null ? null : locale.getLanguage();
  }

  protected static @Nullable Locale getLocaleForComponent(Component component) {
    InputContext context = component.getInputContext();
    return context == null ? null : context.getLocale();
  }

  public static @Nullable String getDisplayLanguageNameForComponent(Component component) {
    Locale locale = getLocaleForComponent(component);
    return locale == null ? null : locale.getDisplayLanguage();
  }

  /**
   * The layout is known to awt alone, any other frontend has none to answer with.
   *
   * @return the language of the keyboard layout of the focused frame, when support of it can be switched on
   */
  public static @Nullable String getSupportedLayoutLanguageName() {
    FocusableFrame frame = IdeFocusManager.getGlobalInstance().getLastFocusedFrame();
    Component component = frame == null ? null : frame.getComponent();
    return component == null || !isSupportedKeyboardLayout(component) ? null : getDisplayLanguageNameForComponent(component);
  }

    private KeyboardSettingsExternalizableState myOptions = new KeyboardSettingsExternalizableState();

  public static KeyboardSettingsExternalizable getInstance() {
    if (ApplicationManager.getApplication().isDisposed()) {
      return new KeyboardSettingsExternalizable();
    }
    else {
      return ApplicationManager.getApplication().getInstance(KeyboardSettingsExternalizable.class);
    }
  }

  @Override
  public @Nullable KeyboardSettingsExternalizableState getState() {
    return myOptions;
  }

  @Override
  public void loadState(KeyboardSettingsExternalizableState state) {
    myOptions = state;
  }

  public boolean isUkrainianKeyboard(Component c) {
    return c != null && "uk".equals(c.getInputContext().getLocale().getLanguage());
  }

  public boolean isNonEnglishKeyboardSupportEnabled() {
    return myOptions.USE_NON_ENGLISH_KEYBOARD;
  }

  public void setNonEnglishKeyboardSupportEnabled(boolean enabled) {
    myOptions.USE_NON_ENGLISH_KEYBOARD = enabled;
  }

}
