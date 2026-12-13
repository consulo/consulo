/*
 * Copyright 2000-2017 JetBrains s.r.o.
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
package consulo.versionControlSystem.impl.internal;

import consulo.document.Document;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.versionControlSystem.lineStatus.VcsRange;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.util.List;

public class SimpleLocalLineStatusTracker extends LocalLineStatusTrackerImpl {
    public SimpleLocalLineStatusTracker(Project project, Document document, VirtualFile virtualFile) {
        super(project, document, virtualFile);
    }

    @Override
    protected VcsRange toRange(DocumentTracker.Block block) {
        return new VcsRange(block.getStart(), block.getEnd(), block.getVcsStart(), block.getVcsEnd(), getOurData(block).getInnerRanges());
    }

    @Override
    @RequiredUIAccess
    public void setBaseRevision(CharSequence vcsContent) {
        setBaseRevisionContent(vcsContent, null);
    }

    protected static class SimpleBlockData implements LocalBlockData {
        private @Nullable List<VcsRange.InnerRange> myInnerRanges;

        @Override
        public @Nullable List<VcsRange.InnerRange> getInnerRanges() {
            return myInnerRanges;
        }

        @Override
        public void setInnerRanges(@Nullable List<VcsRange.InnerRange> innerRanges) {
            myInnerRanges = innerRanges;
        }
    }

    @Override
    protected SimpleBlockData getOurData(DocumentTracker.Block block) {
        if (block.getData() == null) {
            block.setData(new SimpleBlockData());
        }
        return (SimpleBlockData) block.getData();
    }

    public static SimpleLocalLineStatusTracker createTracker(Project project, Document document, VirtualFile virtualFile) {
        return new SimpleLocalLineStatusTracker(project, document, virtualFile);
    }
}
