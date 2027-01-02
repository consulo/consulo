/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package consulo.ide.impl.idea.internal;

import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptorFactory;
import consulo.language.editor.intention.IntentionTool;
import consulo.language.editor.internal.intention.IntentionManagerSettings;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.LegacyDumbAwareAction;
import consulo.util.jdom.JDOMUtil;
import consulo.virtualFileSystem.util.VirtualFileUtil;
import org.jdom.Document;
import org.jdom.Element;

import java.io.File;
import java.io.IOException;

/**
 * @author anna
 * @since 2007-06-28
 */
public class DumpIntentionsAction extends LegacyDumbAwareAction {
    public DumpIntentionsAction() {
        super("Dump Intentions");
    }

    @Override
    @RequiredUIAccess
    public void actionPerformed(AnActionEvent e) {
        UIAccess uiAccess = UIAccess.current();
        FileChooser.chooseFile(FileChooserDescriptorFactory.createSingleFolderDescriptor(), e.getData(Project.KEY), null).whenCompleteAsync((file, chooseError) -> {
            if (file != null) {
                File root = VirtualFileUtil.virtualToIoFile(file);
                Element el = new Element("root");
                for (IntentionTool tool : IntentionManagerSettings.getInstance().getTools()) {
                    Element category = el;
                    for (LocalizeValue group : IntentionManagerSettings.getFullGroupPath(tool)) {
                        category = getOrCreateCategory(category, group.get());
                    }
                    Element metadataElement = new Element("intention");
                    metadataElement.setAttribute("text", tool.getName().get());
                    metadataElement.setAttribute("description", tool.getDescription().get());
                    category.addContent(metadataElement);
                }

                try {
                    JDOMUtil.writeDocument(new Document(el), new File(root, "intentions.xml"), "\n");
                }
                catch (IOException e1) {
                    e1.printStackTrace();
                }
            }
        }, uiAccess);
    }

    private static Element getOrCreateCategory(Element parent, String name) {
        for (Element child : parent.getChildren("category")) {
            if (name.equals(child.getAttributeValue("name"))) {
                return child;
            }
        }
        Element category = new Element("category");
        category.setAttribute("name", name);
        parent.addContent(category);
        return category;
    }

    @Override
    public void update(AnActionEvent e) {
        e.getPresentation().setEnabled(e.hasData(Project.KEY));
    }
}