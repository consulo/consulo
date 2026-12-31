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
import consulo.language.editor.FileColorManager;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

import java.awt.Color;
import java.util.Collection;
import java.util.List;

/**
 * No file and no scope has a color of its own.
 *
 * @author VISTALL
 * @since 2026-12-31
 */
@Singleton
@ServiceImpl(profiles = ComponentProfiles.INTEGRATION_TEST)
public class HeadlessFileColorManager implements FileColorManager {
    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public void setEnabled(boolean enabled) {
    }

    @Override
    public boolean isEnabledForTabs() {
        return false;
    }

    @Override
    public boolean isEnabledForProjectView() {
        return false;
    }

    @Override
    public @Nullable Color getColor(String name) {
        return null;
    }

    @Override
    public Collection<String> getColorNames() {
        return List.of();
    }

    @Override
    @SuppressWarnings("deprecation")
    public @Nullable Color getFileColor(VirtualFile file) {
        return null;
    }

    @Override
    public @Nullable Color getScopeColor(String scopeName) {
        return null;
    }

    @Override
    public boolean isShared(String scopeName) {
        return false;
    }

    @Override
    public boolean isColored(String scopeName, boolean shared) {
        return false;
    }

    @Override
    public @Nullable Color getRendererBackground(VirtualFile file) {
        return null;
    }
}
