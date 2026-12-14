/*
 * Copyright 2013-2025 consulo.io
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
package consulo.configuration.editor.impl.internal;

import org.jspecify.annotations.Nullable;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.fileEditor.FileEditorRequest;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.dumb.DumbAware;
import consulo.configuration.editor.ConfigurationFileEditorProvider;
import consulo.configuration.editor.impl.internal.file.ConfigurationEditorFileImpl;
import consulo.fileEditor.FileEditor;
import consulo.fileEditor.FileEditorProvider;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.VirtualFile;

/**
 * @author VISTALL
 * @since 2025-01-09
 */
@ExtensionImpl
public class ConfigurationFileEditorProviderImpl implements FileEditorProvider<FileEditorRequest<ConfigurationEditorFileImpl>>, DumbAware {
    @Override
    public Coroutine<FileEditorRequest<VirtualFile>, @Nullable FileEditorRequest<ConfigurationEditorFileImpl>> acceptAsync() {
        return FileEditorProvider.acceptFile(ConfigurationEditorFileImpl.class);
    }

    @RequiredUIAccess
    
    @Override
    public FileEditor create(FileEditorRequest<ConfigurationEditorFileImpl> request) {
        ConfigurationEditorFileImpl configurationEditorFile = request.file();
        ConfigurationFileEditorProvider provider = configurationEditorFile.getProvider();
        return provider.createEditor(request.project(), request.file());
    }

    
    @Override
    public String getEditorTypeId() {
        return "CONFIGURATION_EDITOR";
    }
}
