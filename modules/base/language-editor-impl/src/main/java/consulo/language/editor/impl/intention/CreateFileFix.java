/*
 * Copyright 2000-2016 JetBrains s.r.o.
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
package consulo.language.editor.impl.intention;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.util.HtmlBuilder;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.FileDocumentManager;
import consulo.fileEditor.FileEditorManager;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.inspection.LocalQuickFixAndIntentionActionOnPsiElement;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.file.FileTypeManager;
import consulo.language.impl.internal.psi.PsiManagerImpl;
import consulo.language.impl.psi.PsiDirectoryImpl;
import consulo.language.psi.*;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.lang.StringUtil;
import consulo.virtualFileSystem.VirtualFile;
import consulo.virtualFileSystem.fileType.FileType;
import consulo.virtualFileSystem.fileType.FileTypeRegistry;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * @author peter
 */
public class CreateFileFix extends LocalQuickFixAndIntentionActionOnPsiElement {
  private final boolean myIsDirectory;
  private final String myNewFileName;
  private final String myText;
  
  private final Function<String, LocalizeValue> myTextTemplate;
  private boolean myIsAvailable;
  private long myIsAvailableTimeStamp;
  private static final int REFRESH_INTERVAL = 1000;

  public CreateFileFix(
    boolean isDirectory,
    String newFileName,
    PsiDirectory directory,
    @Nullable String text,
    Function<String, LocalizeValue> textTemplate
  ) {
    super(directory);

    myIsDirectory = isDirectory;
    myNewFileName = newFileName;
    myText = text;
    myTextTemplate = textTemplate;
    myIsAvailable = isDirectory || !FileTypeManager.getInstance().getFileTypeByFileName(newFileName).isBinary();
    myIsAvailableTimeStamp = System.currentTimeMillis();
  }

  public CreateFileFix(String newFileName, PsiDirectory directory, String text) {
    this(false, newFileName, directory, text, CodeInsightLocalize::createFileText);
  }

  public CreateFileFix(boolean isDirectory, String newFileName, PsiDirectory directory) {
    this(
        isDirectory,
        newFileName,
        directory,
        null,
        isDirectory ? CodeInsightLocalize::createDirectoryText : CodeInsightLocalize::createFileText
    );
  }

  protected @Nullable String getFileText() {
    return myText;
  }

  @Override
  
  public LocalizeValue getText() {
    return myTextTemplate.apply(myNewFileName);
  }

  @Override
  public void invoke(Project project, PsiFile file, Editor editor, PsiElement startElement, PsiElement endElement) {
    if (isAvailable(project, null, file)) {
      invoke(project, (PsiDirectory)startElement);
    }
  }

  @Override
  public void applyFix() {
    invoke(myStartElement.getProject(), (PsiDirectory)myStartElement.getElement());
  }

  @Override
  public boolean isAvailable(Project project, PsiFile file, PsiElement startElement, PsiElement endElement) {
    PsiDirectory myDirectory = (PsiDirectory)startElement;
    long current = System.currentTimeMillis();

    if (Application.get().isUnitTestMode() || current - myIsAvailableTimeStamp > REFRESH_INTERVAL) {
      myIsAvailable &= myDirectory.getVirtualFile().findChild(myNewFileName) == null;
      myIsAvailableTimeStamp = current;
    }

    return myIsAvailable;
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, Editor editor, PsiFile psiFile) {
    return getDescription();
  }

  @Override
  @RequiredReadAction
  public IntentionPreviewInfo generatePreview(Project project, ProblemDescriptor previewDescriptor) {
    return getDescription();
  }

  private IntentionPreviewInfo getDescription() {
    if (!(getStartElement() instanceof PsiDirectory directory)) {
      return IntentionPreviewInfo.EMPTY;
    }
    HtmlBuilder builder = new HtmlBuilder().append(getText());
    if (myNewFileName.contains("/")) {
      builder.br().append(CodeInsightLocalize.intentionDescriptionIncludingIntermediateDirectories());
    }
    builder.br().append(CodeInsightLocalize.intentionDescriptionInsideDirectory(directory.getVirtualFile().getPresentableUrl()));
    return new IntentionPreviewInfo.Html(builder.toFragment());
  }

  private void invoke(Project project, PsiDirectory myDirectory) throws IncorrectOperationException {
    myIsAvailableTimeStamp = 0; // to revalidate applicability

    try {
      if (myIsDirectory) {
        myDirectory.createSubdirectory(myNewFileName);
      }
      else {
        String newFileName = myNewFileName;
        String newDirectories = null;
        if (myNewFileName.contains("/")) {
          int pos = myNewFileName.lastIndexOf("/");
          newFileName = myNewFileName.substring(pos + 1);
          newDirectories = myNewFileName.substring(0, pos);
        }
        PsiDirectory directory = myDirectory;
        if (newDirectories != null) {
          try {
            VirtualFileUtil.createDirectoryIfMissing(myDirectory.getVirtualFile(), newDirectories);
            VirtualFile vfsDir = VirtualFileUtil.findRelativeFile(myDirectory.getVirtualFile(), ArrayUtil.toStringArray(StringUtil.split(newDirectories, "/")));
            directory = new PsiDirectoryImpl((PsiManagerImpl)myDirectory.getManager(), vfsDir);
          }
          catch (IOException e) {
            throw new IncorrectOperationException(e.getMessage());
          }
        }
        PsiFile newFile = directory.createFile(newFileName);
        String text = getFileText();

        if (text != null) {
          FileType type = FileTypeRegistry.getInstance().getFileTypeByFileName(newFileName);
          PsiFile psiFile = PsiFileFactory.getInstance(project).createFileFromText("_" + newFileName, type, text);
          PsiElement psiElement = CodeStyleManager.getInstance(project).reformat(psiFile);
          text = psiElement.getText();
        }

        openFile(project, directory, newFile, text);
      }
    }
    catch (IncorrectOperationException e) {
      myIsAvailable = false;
    }
  }

  /**
   * Starts opening of the created file, the returned future is completed on UI thread after the text is set
   */
  protected CompletableFuture<?> openFile(Project project, PsiDirectory directory, PsiFile newFile, @Nullable String text) {
    UIAccess uiAccess = UIAccess.current();
    FileEditorManager editorManager = FileEditorManager.getInstance(directory.getProject());
    return editorManager.openFileAsync(newFile.getVirtualFile(), true).whenCompleteAsync((result, error) -> {
      if (error != null || text == null || project.isDisposed() || !newFile.isValid()) {
        return;
      }

      // JSP is not safe to edit via Psi
      Editor textEditor = result.getTextEditor();
      if (textEditor == null || textEditor.isDisposed()) {
        return;
      }

      Document document = textEditor.getDocument();
      CommandProcessor.getInstance().newCommand()
        .project(project)
        .inWriteAction()
        .run(() -> {
          document.setText(text);

          if (Application.get().isUnitTestMode()) {
            FileDocumentManager.getInstance().saveDocument(document);
          }
          PsiDocumentManager.getInstance(project).commitDocument(document);
        });
    }, uiAccess);
  }
}
