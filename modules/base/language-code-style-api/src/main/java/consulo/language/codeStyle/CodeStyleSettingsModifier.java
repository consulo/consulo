// Copyright 2000-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.language.codeStyle;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ExtensionAPI;
import consulo.component.extension.ExtensionPointName;
import consulo.component.util.ModificationTracker;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Changes the code style of a single file, on top of the settings of the project. The first modifier which changes something wins.
 *
 * @see CodeStyleFileLayer
 */
@ExtensionAPI(ComponentScope.APPLICATION)
public interface CodeStyleSettingsModifier {
    ExtensionPointName<CodeStyleSettingsModifier> EP_NAME = ExtensionPointName.create(CodeStyleSettingsModifier.class);

    /**
     * Puts what has to be changed into the layer. Everything the decision depends on has to be added to the layer as well, even when
     * nothing is changed, see {@link CodeStyleFileLayer#addDependency(ModificationTracker)}.
     *
     * @param layer    The layer to fill.
     * @param settings The settings of the project, only to read them.
     * @param file     The PSI file for which a modification is to be made.
     */
    @RequiredReadAction
    void modifySettings(CodeStyleFileLayer layer, CodeStyleSettings settings, PsiFile file);

    /**
     * Checks if the modifier may potentially override project code style settings. This may include enabled/disabled flag in settings,
     * a presence of certain files and etc. The method is called on a pooled thread and thus may not return immediately.
     *
     * @param project The project to check the overriding status for.
     * @return True if the modifier may override project setting, false otherwise (default).
     */
    default boolean mayOverrideSettingsOf(Project project) {
        return false;
    }

    /**
     * @return The name of the modifier to be shown in UI.
     */
    LocalizeValue getName();

    /**
     * @param layer The layer filled by this modifier.
     * @param file  The PSI file the layer was made for.
     * @return The UI contributor or null if code style changes should not be indicated in the status bar.
     * @see CodeStyleStatusBarUIContributor
     */
    @Nullable CodeStyleStatusBarUIContributor getStatusBarUiContributor(CodeStyleFileLayer layer, PsiFile file);

    /**
     * @return The function which disables the modifier in the given code style settings or by other means. It is purely programmatic and
     * doesn't perform any UI operations by itself. {@code null} means that programmatic disabling is not available.
     */
    default @Nullable Consumer<CodeStyleSettings> getDisablingFunction() {
        return null;
    }
}
