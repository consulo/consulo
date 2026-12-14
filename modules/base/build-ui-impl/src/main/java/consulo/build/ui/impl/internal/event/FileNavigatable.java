// Copyright 2000-2017 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.build.ui.impl.internal.event;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigateOptions;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRunner;
import consulo.virtualFileSystem.VirtualFileManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.build.ui.FilePosition;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.lazy.LazyValue;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * @author Vladislav.Soroka
 */
public class FileNavigatable implements Navigatable {
    private final Project myProject;
    private final Supplier<@Nullable OpenFileDescriptor> myValue;
    private final FilePosition myFilePosition;

    public FileNavigatable(Project project, FilePosition filePosition) {
        myProject = project;
        myFilePosition = filePosition;
        myValue = LazyValue.nullable(this::createDescriptor);
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
            Navigatable descriptor = getFileDescriptor();
            if (descriptor != null) {
                return descriptor;
            }
            return null;
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        Navigatable descriptor = getFileDescriptor();
        return descriptor != null ? descriptor.calcNavigateOptions() : NavigateOptions.NONE;
    }

    public @Nullable OpenFileDescriptor getFileDescriptor() {
        return myValue.get();
    }

    public FilePosition getFilePosition() {
        return myFilePosition;
    }

    private @Nullable OpenFileDescriptor createDescriptor() {
        OpenFileDescriptor descriptor = null;
        VirtualFile file = VirtualFileManager.getInstance().findFileByNioPath(myFilePosition.getPath());
        if (file != null) {
            OpenFileDescriptorFactory factory = OpenFileDescriptorFactory.getInstance(myProject);
            descriptor = factory.newBuilder(file)
                .line(myFilePosition.startLine())
                .column(myFilePosition.startColumn())
                .build();
        }
        return descriptor;
    }
}
