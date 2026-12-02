/*
 * Copyright 2013-2026 consulo.io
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
package consulo.application.internal;

import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.constraint.ConstrainedExecution;
import consulo.component.ComponentManager;
import consulo.ui.ModalityState;
import org.jetbrains.annotations.TestOnly;

/**
 * What non-blocking read actions and UI executors need from the layers above the application: when a project is out
 * of dumb mode, when its documents are committed, and which objects are too common to coalesce by.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@ServiceAPI(ComponentScope.APPLICATION)
public interface NonBlockingReadActionSupport {
    /**
     * Satisfied when the project is not indexing.
     */
    ConstrainedExecution.ContextConstraint inSmartMode(ComponentManager project);

    /**
     * Satisfied when every document of the project is committed.
     */
    ConstrainedExecution.ContextConstraint withDocumentsCommitted(ComponentManager project, ModalityState modalityState);

    /**
     * True for an object shared so widely - a file, an editor, a PSI element - that coalescing by it alone would merge
     * unrelated computations.
     */
    boolean isTooCommon(Object o);

    /**
     * Runs the UI events queued so far - tests wait for computations that hand their result to the UI.
     */
    @TestOnly
    void dispatchUIEvents();
}
