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
package consulo.ide.impl.idea.openapi.fileTypes.impl;

import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.ApplicationPropertiesComponent;
import consulo.component.persist.State;
import consulo.component.persist.Storage;
import consulo.component.persist.scheme.SchemeManagerFactory;
import consulo.ide.impl.idea.openapi.fileTypes.ex.FileTypeChooser;
import consulo.language.impl.internal.fileType.FileTypeManagerImpl;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.UnknownFileType;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.jspecify.annotations.Nullable;

/**
 * A file of an unknown type gets the one the user associates its name with, in a dialog.
 *
 * @author VISTALL
 * @since 2026-12-02
 */
@Singleton
@ServiceImpl
@State(name = "FileTypeManager", storages = @Storage("filetypes.xml"), additionalExportFile = FileTypeManagerImpl.FILE_SPEC)
public class IdeFileTypeManagerImpl extends FileTypeManagerImpl {
    @Inject
    public IdeFileTypeManagerImpl(
        Application application,
        SchemeManagerFactory schemeManagerFactory,
        ApplicationPropertiesComponent propertiesComponent
    ) {
        super(application, schemeManagerFactory, propertiesComponent);
    }

    @Override
    @RequiredUIAccess
    public @Nullable FileType getKnownFileTypeOrAssociate(VirtualFile file) {
        FileType type = file.getFileType();
        if (type == UnknownFileType.INSTANCE) {
            type = FileTypeChooser.associateFileType(file.getName());
        }

        return type;
    }

    @Override
    @RequiredUIAccess
    public @Nullable FileType getKnownFileTypeOrAssociate(VirtualFile file, Project project) {
        return FileTypeChooser.getKnownFileTypeOrAssociate(file, project);
    }

    @Override
    @RequiredUIAccess
    public @Nullable FileType getKnownFileTypeOrAssociate(String fileName) {
        return FileTypeChooser.getKnownFileTypeOrAssociate(fileName);
    }
}
