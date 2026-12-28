// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.impl.internal.inlay.setting;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.editor.inlay.setting.InlayProviderSettingsModel;

/**
 * Settings a group of hints has as a whole.
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface InlayGroupSettingProvider {
    InlayGroup getGroup();

    InlayProviderSettingsModel createModel();
}
