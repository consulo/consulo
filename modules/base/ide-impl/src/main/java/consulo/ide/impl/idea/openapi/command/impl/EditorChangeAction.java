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
package consulo.ide.impl.idea.openapi.command.impl;

import consulo.undoRedo.BasicUndoableAction;
import consulo.undoRedo.UnexpectedUndoException;
import consulo.document.event.DocumentEvent;
import consulo.document.impl.DocumentImpl;
import consulo.project.Project;
import consulo.project.ProjectManager;
import consulo.virtualFileSystem.status.FileStatusManager;
import consulo.virtualFileSystem.status.impl.internal.FileStatusManagerImpl;
import consulo.virtualFileSystem.VirtualFile;
import consulo.language.file.light.LightVirtualFile;
import consulo.index.io.CompressionUtil;

public class EditorChangeAction extends BasicUndoableAction {
  private final int myOffset;
  private final int myMoveOffset;
  private final Object myOldString;
  private final Object myNewString;
  private final long myOldTimeStamp;
  private final long myNewTimeStamp;
  private final int myOldDocumentLength;
  private final int myNewDocumentLength;

  public EditorChangeAction(DocumentEvent e) {
    this((DocumentImpl)e.getDocument(), e.getOffset(), e.getMoveOffset(), e.getOldFragment(), e.getNewFragment(), e.getOldTimeStamp());
  }

  private EditorChangeAction(DocumentImpl document,
                             int offset,
                             int moveOffset,
                             CharSequence oldString,
                             CharSequence newString,
                             long oldTimeStamp) {
    super(document);
    myOffset = offset;
    myMoveOffset = moveOffset;
    myOldString = CompressionUtil.compressStringRawBytes(oldString);
    myNewString = CompressionUtil.compressStringRawBytes(newString);
    myOldTimeStamp = oldTimeStamp;
    myNewTimeStamp = document.getModificationStamp();
    myNewDocumentLength = document.getTextLength();
    myOldDocumentLength = myNewDocumentLength - newString.length() + oldString.length();
  }

  @Override
  public void undo() throws UnexpectedUndoException {
    doChange(myNewDocumentLength, myOldString, myOldDocumentLength, myOldTimeStamp);
  }

  @Override
  public void redo() throws UnexpectedUndoException {
    doChange(myOldDocumentLength, myNewString, myNewDocumentLength, myNewTimeStamp);
  }

  private void doChange(int fromLength, Object to, int toLength, long toTimeStamp) throws UnexpectedUndoException {
    DocumentImpl document = getDocument();
    if (document.getTextLength() != fromLength) throw new UnexpectedUndoException("Unexpected document state");

    DocumentUndoProvider.startDocumentUndo(document);
    try {
      CharSequence toString = CompressionUtil.uncompressStringRawBytes(to);
      int fromStringLength = toString.length() - toLength + fromLength;
      // the stamp is restored by the change itself, so its listeners already see the document with the stamp it is left with
      document.replaceString(myOffset, myOffset + fromStringLength, myMoveOffset, toString, toTimeStamp, false);
    }
    finally {
      DocumentUndoProvider.finishDocumentUndo(document);
    }
    refreshFileStatus();
  }

  private void refreshFileStatus() {
    VirtualFile f = getAffectedDocuments()[0].getFile();
    if (f == null || f instanceof LightVirtualFile) return;

    for (Project each : ProjectManager.getInstance().getOpenProjects()) {
      FileStatusManagerImpl statusManager = (FileStatusManagerImpl)FileStatusManager.getInstance(each);
      statusManager.refreshFileStatusFromDocument(f, getDocument());
    }
  }

  private DocumentImpl getDocument() {
    return (DocumentImpl)getAffectedDocuments()[0].getDocument();
  }

  @Override
  
  public String toString() {
    return "editor change: '" + myOldString + "' to '" + myNewString + "'" + " at: " + myOffset;
  }
}

