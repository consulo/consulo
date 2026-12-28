// Copyright 2000-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.editor.inlay.setting;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.disposer.Disposable;
import consulo.language.Language;
import consulo.language.editor.inlay.InlayGroup;
import consulo.language.psi.PsiFile;
import consulo.localize.LocalizeValue;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What the Inlay Hints page shows for one provider of hints.
 * <p/>
 * The model holds the values the user has chosen so far. They reach the settings in {@link #apply()}, and are read
 * from there in {@link #reset()}, which is called before anything else is asked.
 */
public abstract class InlayProviderSettingsModel {
    private final String myId;
    private final Language myLanguage;

    private boolean myEnabled;
    private Runnable myChangeListener = () -> {
    };

    protected InlayProviderSettingsModel(String id, Language language) {
        myId = id;
        myLanguage = language;
    }

    /**
     * @return whether the hints are enabled in the settings
     */
    protected abstract boolean loadEnabled();

    protected abstract void storeEnabled(boolean enabled);

    public abstract LocalizeValue getName();

    public final String getId() {
        return myId;
    }

    /**
     * @return the language of the hints and of the preview, {@link Language#ANY} when they belong to no language
     */
    public final Language getLanguage() {
        return myLanguage;
    }

    public InlayGroup getGroup() {
        return InlayGroup.OTHER_GROUP;
    }

    public LocalizeValue getDescription() {
        return LocalizeValue.empty();
    }

    public final boolean isEnabled() {
        return myEnabled;
    }

    public final void setEnabled(boolean enabled) {
        myEnabled = enabled;
    }

    /**
     * The kinds of hints which can be turned off one by one. They are the check boxes below the one of the provider.
     */
    public List<InlaySettingsOption> getOptions() {
        return List.of();
    }

    /**
     * The methods the hints are not shown for, when the provider has such a list.
     */
    public @Nullable InlayExcludeList getExcludeList() {
        return null;
    }

    /**
     * Controls for what is neither a check box nor the exclude list. They change the model, never the settings, and call
     * {@link #fireChanged()} after it.
     */
    @RequiredUIAccess
    public @Nullable Component createComponent(Disposable uiDisposable) {
        return null;
    }

    /**
     * @param option the selected option, or null when the provider itself is selected
     */
    public @Nullable String getPreviewText(@Nullable InlaySettingsOption option) {
        return null;
    }

    /**
     * Collects the hints of the preview with the values of the model.
     *
     * @param editor shows the preview, and has no hints but those of an earlier call
     * @param file   the text of the preview
     * @param option the selected option, or null when the provider itself is selected
     * @return puts the hints into the editor, called on the UI thread
     */
    @RequiredReadAction
    public @Nullable Runnable collectPreview(Editor editor, PsiFile file, @Nullable InlaySettingsOption option) {
        return null;
    }

    public boolean isModified() {
        InlayExcludeList excludeList = getExcludeList();
        return myEnabled != loadEnabled()
            || getOptions().stream().anyMatch(InlaySettingsOption::isModified)
            || excludeList != null && excludeList.isModified();
    }

    public void apply() {
        getOptions().forEach(InlaySettingsOption::apply);
        InlayExcludeList excludeList = getExcludeList();
        if (excludeList != null) {
            excludeList.apply();
        }
        storeEnabled(myEnabled);
    }

    public void reset() {
        myEnabled = loadEnabled();
        getOptions().forEach(InlaySettingsOption::reset);
        InlayExcludeList excludeList = getExcludeList();
        if (excludeList != null) {
            excludeList.reset();
        }
    }

    /**
     * The page listens to the model it shows, to update the preview.
     */
    public final void setChangeListener(Runnable changeListener) {
        myChangeListener = changeListener;
    }

    protected final void fireChanged() {
        myChangeListener.run();
    }

    @Override
    public String toString() {
        return "InlayProviderSettingsModel[" + myLanguage.getID() + ", " + myId + ", isEnabled=" + myEnabled + "]";
    }
}
