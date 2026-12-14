/*
 * Copyright 2013-2024 consulo.io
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
package consulo.execution.debug.impl.internal;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.annotation.component.ServiceImpl;
import consulo.execution.debug.XSourcePosition;
import consulo.execution.debug.XSourcePositionFactory;
import consulo.language.psi.PsiElement;
import consulo.navigation.Navigatable;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Singleton;

/**
 * @author VISTALL
 * @since 2024-12-10
 */
@ServiceImpl
@Singleton
public class XSourcePositionFactoryImpl implements XSourcePositionFactory {
    public static class XSourcePositionNavigatable implements Navigatable {
        private final Project myProject;
        private final XSourcePosition myPosition;

        public XSourcePositionNavigatable(Project project, XSourcePosition position) {
            myProject = project;
            myPosition = position;
        }

        @Override
        public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
            return Navigatable.navigationTo(request -> {
                return XSourcePositionImpl.createOpenFileDescriptor(myProject, myPosition);
            });
        }

        @Override
        public NavigateOptions calcNavigateOptions() {
            return NavigateOptions.of(myPosition.getFile().isValid());
        }

    }

    @Override
    public @Nullable XSourcePosition createPosition(@Nullable VirtualFile file, int line) {
        return file == null ? null : XSourcePositionImpl.create(file, line);
    }

    @Override
    public @Nullable XSourcePosition createPosition(@Nullable VirtualFile file, int line, int column) {
        return file == null ? null : XSourcePositionImpl.create(file, line, column);
    }

    @Override
    public @Nullable XSourcePosition createPositionByOffset(VirtualFile file, int offset) {
        return XSourcePositionImpl.createByOffset(file, offset);
    }

    @Override
    public @Nullable XSourcePosition createPositionByElement(PsiElement element) {
        return XSourcePositionImpl.createByElement(element);
    }

    
    @Override
    public Navigatable createDefaultNavigatable(Project project, XSourcePosition position) {
        return new XSourcePositionNavigatable(project, position);
    }
}
