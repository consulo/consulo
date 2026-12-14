/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package consulo.ide.impl.idea.codeInsight.hint;

import consulo.navigation.NavigationRunner;
import consulo.annotation.component.ExtensionImpl;
import consulo.language.editor.inspection.TooltipLinkHandler;
import consulo.logging.Logger;
import consulo.codeEditor.Editor;
import consulo.fileEditor.impl.internal.OpenFileDescriptorImpl;
import consulo.virtualFileSystem.LocalFileSystem;
import consulo.virtualFileSystem.VirtualFile;

/**
 * Handles tooltip links in format <code>#navigation/file_path:offset</code>.
 * On a click opens specified file in an editor and positions caret to the given offset.
 */
@ExtensionImpl
public class NavigationLinkHandler extends TooltipLinkHandler {
  private static final Logger LOG = Logger.getInstance(NavigationLinkHandler.class);

  
  @Override
  public String getPrefix() {
    return "#navigation/";
  }

  @Override
  public boolean handleLink(String refSuffix, Editor editor) {
    int pos = refSuffix.lastIndexOf(':');
    if (pos <= 0 || pos == refSuffix.length() - 1) {
      LOG.error("Malformed suffix: " + refSuffix);
      return true;
    }

    String path = refSuffix.substring(0, pos);
    VirtualFile vFile = LocalFileSystem.getInstance().findFileByPath(path);
    if (vFile == null) {
      LOG.error("Unknown file: " + path);
      return true;
    }

    int offset;
    try {
      offset = Integer.parseInt(refSuffix.substring(pos + 1));
    }
    catch (NumberFormatException e) {
      LOG.error("Malformed suffix: " + refSuffix);
      return true;
    }

    NavigationRunner.navigate(editor.getProject(), new OpenFileDescriptorImpl(editor.getProject(), vFile, offset), true);
    return true;
  }
}
