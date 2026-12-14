/*
 * Copyright 2000-2015 JetBrains s.r.o.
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
package consulo.diff.impl.internal.content;

import consulo.navigation.NavigateOptions;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationRequest;
import consulo.navigation.NavigationResult;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.diff.Diff;
import consulo.application.util.diff.FilesTooBigForDiffException;
import consulo.diff.content.DiffContentBase;
import consulo.diff.content.DocumentContent;
import consulo.diff.util.LineCol;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.navigation.Navigatable;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.platform.LineSeparator;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import org.jspecify.annotations.Nullable;

import java.nio.charset.Charset;

/**
 * Allows to compare some text associated with document.
 */
public class DocumentContentImpl extends DiffContentBase implements DocumentContent {
  private final @Nullable Project myProject;

  private final Document myDocument;

  private final @Nullable FileType myType;
  private final @Nullable VirtualFile myHighlightFile;

  private final @Nullable LineSeparator mySeparator;
  private final @Nullable Charset myCharset;
  private final @Nullable Boolean myBOM;

  public DocumentContentImpl(Document document) {
    this(null, document, null, null, null, null, null);
  }

  public DocumentContentImpl(@Nullable Project project,
                             Document document,
                             @Nullable FileType type,
                             @Nullable VirtualFile highlightFile,
                             @Nullable LineSeparator separator,
                             @Nullable Charset charset,
                             @Nullable Boolean bom) {
    myProject = project;
    myDocument = document;
    myType = type;
    myHighlightFile = highlightFile;
    mySeparator = separator;
    myCharset = charset;
    myBOM = bom;
  }

  public @Nullable Project getProject() {
    return myProject;
  }

  @Override
  public Document getDocument() {
    return myDocument;
  }

  @Override
  public @Nullable VirtualFile getHighlightFile() {
    return myHighlightFile;
  }

  @Override
  public @Nullable Navigatable getNavigatable(LineCol position) {
    if (myProject == null || getHighlightFile() == null || !getHighlightFile().isValid()) return null;
    return new MyNavigatable(myProject, getHighlightFile(), getDocument(), position);
  }

  @Override
  public @Nullable Navigatable getNavigatable() {
    return getNavigatable(new LineCol(0));
  }

  @Override
  public @Nullable LineSeparator getLineSeparator() {
    return mySeparator;
  }

  @Override
  public @Nullable Boolean hasBom() {
    return myBOM;
  }

  @Override
  public @Nullable FileType getContentType() {
    return myType;
  }

  @Override
  public @Nullable Charset getCharset() {
    return myCharset;
  }

  private static class MyNavigatable implements Navigatable {
    private final Project myProject;
    
    private final VirtualFile myTargetFile;
    
    private final Document myDocument;
    
    private final LineCol myPosition;

    public MyNavigatable(Project project, VirtualFile targetFile, Document document, LineCol position) {
      myProject = project;
      myTargetFile = targetFile;
      myDocument = document;
      myPosition = position;
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.navigationTo(request -> {
          Document targetDocument = FileDocumentManager.getInstance().getDocument(myTargetFile);
          LineCol targetPosition = translatePosition(myDocument, targetDocument, myPosition);
          OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(myProject)
                                                                   .newBuilder(myTargetFile)
                                                                   .line(targetPosition.line())
                                                                   .column(targetPosition.column())
                                                                   .build();
          return descriptor.calcNavigateOptions().canNavigate() ? descriptor : null;
        });
    }

    @Override
    @RequiredReadAction
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.of(myTargetFile.isValid(), false);
    }

    private static LineCol translatePosition(Document fromDocument, @Nullable Document toDocument, LineCol position) {
      try {
        if (toDocument == null) return position;
        int targetLine = Diff.translateLine(fromDocument.getCharsSequence(), toDocument.getCharsSequence(), position.line(), true);
        return new LineCol(targetLine, position.column());
      }
      catch (FilesTooBigForDiffException ignore) {
        return position;
      }
    }
  }
}
