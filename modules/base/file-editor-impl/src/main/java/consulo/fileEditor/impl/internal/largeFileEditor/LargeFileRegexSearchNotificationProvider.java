// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.fileEditor.impl.internal.largeFileEditor;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.codeEditor.Editor;
import consulo.fileEditor.EditorNotificationBuilder;
import consulo.fileEditor.EditorNotificationProvider;
import consulo.fileEditor.EditorNotifications;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.LargeFileEditor;
import consulo.fileEditor.localize.FileEditorLocalize;
import consulo.util.dataholder.Key;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

@ExtensionImpl
public final class LargeFileRegexSearchNotificationProvider implements EditorNotificationProvider, DumbAware {
    private static final Key<Boolean> HIDDEN_KEY = Key.create("large.file.editor.regex.search.notification.hidden");

    @Override
    public String getId() {
        return "large-file-regex-search";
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
        if (editor.getUserData(HIDDEN_KEY) != null || !largeFileEditor.getSearchManager().canShowRegexSearchWarning()) {
            return null;
        }

        return builderFactory.get()
            .asWarning()
            // a match is searched in two pages at once
            .withText(FileEditorLocalize.messageWarningAboutRegexSearchLimitations(largeFileEditor.getPageSize() * 2 / 1000))
            .withAction(FileEditorLocalize.largeFileEditorNotificationHide(), event -> {
                editor.putUserData(HIDDEN_KEY, true);
                EditorNotifications.getInstance(largeFileEditor.getProject()).updateNotifications(file);
            });
    }
}
