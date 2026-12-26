// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.psi.internal;

/**
 * A utility for marking some of the operation as external changes.
 * It is useful for detecting of some of the changes to {@link consulo.document.Document} were performed by some other party than the user themselves
 */
public final class ExternalChangeActionUtil {
    private ExternalChangeActionUtil() {
    }

    public static boolean isExternalChangeInProgress() {
        return PsiExternalChangeService.getInstance().isExternalChangeActionInProgress();
    }

    public static boolean isExternalDocumentChangeInProgress() {
        return PsiExternalChangeService.getInstance().isExternalDocumentChangeInProgress();
    }

    public static Runnable externalChangeAction(Runnable action) {
        return () -> PsiExternalChangeService.getInstance().withExternalChange(action);
    }

    public static Runnable externalDocumentChangeAction(Runnable action) {
        return () -> PsiExternalChangeService.getInstance().withExternalDocumentChange(action);
    }
}
