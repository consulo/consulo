// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.diff;

import consulo.application.progress.ProgressIndicator;
import consulo.component.ProcessCanceledException;
import consulo.diff.DiffContentFactory;
import consulo.diff.DiffRequestFactory;
import consulo.diff.chain.DiffRequestProducer;
import consulo.diff.chain.DiffRequestProducerException;
import consulo.diff.content.DiffContent;
import consulo.diff.localize.DiffLocalize;
import consulo.diff.request.DiffRequest;
import consulo.diff.request.SimpleDiffRequest;
import consulo.diff.util.DiffUtil;
import consulo.project.Project;
import consulo.util.dataholder.UserDataHolder;
import consulo.versionControlSystem.FilePath;
import consulo.versionControlSystem.VcsDataKeys;
import consulo.versionControlSystem.change.PresentableChange;
import consulo.versionControlSystem.impl.internal.change.ui.ChangesTreeGroupKind;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.status.FileStatus;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public final class UnversionedDiffRequestProducer implements DiffRequestProducer, PresentableChange {
    private final @Nullable Project myProject;
    private final FilePath myPath;
    private final Object myTag;

    private UnversionedDiffRequestProducer(@Nullable Project project, FilePath path, Object tag) {
        myProject = project;
        myPath = path;
        myTag = tag;
    }

    @Override
    public FilePath getFilePath() {
        return myPath;
    }

    @Override
    public FileStatus getFileStatus() {
        return FileStatus.UNKNOWN;
    }

    @Override
    public Object getTag() {
        return myTag;
    }

    @Override
    public String getName() {
        return myPath.getPresentableUrl();
    }

    @Override
    public DiffRequest process(UserDataHolder context, ProgressIndicator indicator)
        throws DiffRequestProducerException, ProcessCanceledException {
        VirtualFile file = myPath.getVirtualFile();
        if (file == null) {
            throw new DiffRequestProducerException(DiffLocalize.errorCantShowDiffFileNotFound().get());
        }
        return createRequest(myProject, file);
    }

    public static UnversionedDiffRequestProducer create(@Nullable Project project, FilePath path) {
        return create(project, path, ChangesTreeGroupKind.UNVERSIONED);
    }

    public static UnversionedDiffRequestProducer create(@Nullable Project project, FilePath path, Object tag) {
        return new UnversionedDiffRequestProducer(project, path, tag);
    }

    private static DiffRequest createRequest(@Nullable Project project, VirtualFile file) {
        DiffContentFactory contentFactory = DiffContentFactory.getInstance();
        DiffContent content1 = contentFactory.createEmpty();
        DiffContent content2 = contentFactory.create(project, file);

        String title2 = DiffLocalize.mergeVersionTitleCurrent().get();
        SimpleDiffRequest request = new SimpleDiffRequest(DiffRequestFactory.getInstance().getTitle(file), content1, content2, null, title2);

        DiffUtil.putDataKey(request, VcsDataKeys.CURRENT_UNVERSIONED, file);
        return request;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        UnversionedDiffRequestProducer producer = (UnversionedDiffRequestProducer) o;
        return Objects.equals(myPath, producer.myPath);
    }

    @Override
    public int hashCode() {
        return myPath.hashCode();
    }
}
