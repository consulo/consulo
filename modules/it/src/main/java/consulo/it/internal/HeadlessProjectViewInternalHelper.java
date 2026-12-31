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
package consulo.it.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ServiceImpl;
import consulo.language.impl.internal.psi.AstLoadingFilter;
import consulo.project.ui.view.internal.ProjectViewInternalHelper;
import consulo.util.lang.function.ThrowingSupplier;
import jakarta.inject.Singleton;

import java.util.function.Supplier;

/**
 * The project view is not a part of the headless application, while the nodes of other trees are made of its nodes.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.INTEGRATION_TEST)
public class HeadlessProjectViewInternalHelper implements ProjectViewInternalHelper {
    @Override
    public <T, E extends Throwable> T disallowTreeLoading(ThrowingSupplier<? extends T, E> computable, Supplier<String> debugInfo)
        throws E {
        return AstLoadingFilter.disallowTreeLoading(computable, debugInfo);
    }
}
