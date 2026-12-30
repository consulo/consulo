// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.ApplicationPropertiesComponent;
import consulo.application.dumb.DumbAware;
import consulo.codeEditor.Editor;
import consulo.fileEditor.EditorNotificationBuilder;
import consulo.fileEditor.EditorNotificationProvider;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.LargeFileEditor;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

@ExtensionImpl
public final class LargeFileNotificationProvider implements EditorNotificationProvider, DumbAware {
    private static final Key<Boolean> HIDDEN_KEY = Key.create("large.file.editor.notification.hidden");
    private static final String DISABLE_KEY = "large.file.editor.notification.disabled";

    @Override
    public String getId() {
        return "large-file";
    }

    @RequiredReadAction
    @Override
    public @Nullable EditorNotificationBuilder buildNotification(
        VirtualFile file,
        FileEditor fileEditor,
        Supplier<EditorNotificationBuilder> builderFactory
    ) {
        if (!(fileEditor instanceof LargeFileEditor largeFileEditor)) {
            return null;
        }

        Editor editor = largeFileEditor.getEditor();
        if (editor.getUserData(HIDDEN_KEY) != null || ApplicationPropertiesComponent.getInstance().isTrueValue(DISABLE_KEY)) {
            return null;
        }

        EditorNotifications notifications = EditorNotifications.getInstance(largeFileEditor.getProject());
        return builderFactory.get()
            .asWarning()
            .withText(FileEditorLocalize.largeFileEditorNotificationTextTheFileIsTooLargeSoShowingInReadOnlyMode(
                StringUtil.formatFileSize(file.getLength())
            ))
            .withAction(FileEditorLocalize.largeFileEditorNotificationHide(), event -> {
                editor.putUserData(HIDDEN_KEY, true);
                notifications.updateNotifications(file);
            })
            .withAction(FileEditorLocalize.largeFileEditorNotificationDontShowAgain(), event -> {
                ApplicationPropertiesComponent.getInstance().setValue(DISABLE_KEY, true);
                notifications.updateAllNotifications();
            });
    }
}
