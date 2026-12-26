// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.language.psi.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import jakarta.inject.Singleton;

@Singleton
@ServiceAPI(ComponentScope.APPLICATION)
@ServiceImpl
public class PsiExternalChangeService {
    static PsiExternalChangeService getInstance() {
        return Application.get().getInstance(PsiExternalChangeService.class);
    }

    private volatile boolean myExternalChangeActionInProgress;

    private volatile boolean myExternalDocumentChangeInProgress;

    boolean isExternalChangeActionInProgress() {
        return myExternalChangeActionInProgress;
    }

    boolean isExternalDocumentChangeInProgress() {
        return myExternalDocumentChangeInProgress;
    }

    void withExternalChange(Runnable action) {
        boolean currentValue = myExternalChangeActionInProgress;
        myExternalChangeActionInProgress = true;
        try {
            action.run();
        }
        finally {
            myExternalChangeActionInProgress = currentValue;
        }
    }

    void withExternalDocumentChange(Runnable action) {
        withExternalChange(() -> {
            boolean currentValue = myExternalDocumentChangeInProgress;
            myExternalDocumentChangeInProgress = true;
            try {
                action.run();
            }
            finally {
                myExternalDocumentChangeInProgress = currentValue;
            }
        });
    }
}
