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
package consulo.ide.action.ui;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.WriteAction;
import consulo.fileTemplate.AttributesDefaults;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.fileTemplate.FileTemplateParseException;
import consulo.fileTemplate.FileTemplateUtil;
import consulo.ide.action.CreateFileAction;
import consulo.ide.localize.IdeLocalize;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.MessageBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A template with the variables which are known, and those the user has to be asked for.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class CreateFromTemplateRequest {
    private static final Logger LOG = Logger.getInstance(CreateFromTemplateRequest.class);

    private static final String IO_EXCEPTION_PREFIX = "java.io.IOException:";

    private final PsiDirectory myDirectory;
    private final FileTemplate myTemplate;
    private final @Nullable AttributesDefaults myAttributesDefaults;
    private final Map<String, Object> myProperties;
    private final List<String> myUnsetAttributes = new ArrayList<>();
    private boolean myAskFileName;
    private @Nullable FileTemplateParseException myParseError;

    @RequiredReadAction
    CreateFromTemplateRequest(
        PsiDirectory directory,
        FileTemplate template,
        @Nullable AttributesDefaults attributesDefaults,
        @Nullable Map<String, Object> defaultProperties
    ) {
        myDirectory = directory;
        myTemplate = template;
        myAttributesDefaults = attributesDefaults;

        Project project = directory.getProject();
        myProperties = new HashMap<>(
            defaultProperties == null ? FileTemplateManager.getInstance(project).getDefaultVariables() : defaultProperties
        );
        FileTemplateUtil.fillDefaultProperties(myProperties, directory);

        if (attributesDefaults != null && attributesDefaults.isFixedName()) {
            myProperties.put(FileTemplate.ATTRIBUTE_NAME, attributesDefaults.getDefaultFileName());
        }
        else {
            myAskFileName = FileTemplateUtil.findHandler(template).isNameRequired();
        }

        try {
            for (String attribute : template.getUnsetAttributes(myProperties, project)) {
                if (attribute.equals(FileTemplate.ATTRIBUTE_NAME)) {
                    // the name has a field of its own
                    myAskFileName = true;
                }
                else {
                    myUnsetAttributes.add(attribute);
                }
            }
        }
        catch (FileTemplateParseException e) {
            myParseError = e;
        }
    }

    Project getProject() {
        return myDirectory.getProject();
    }

    FileTemplate getTemplate() {
        return myTemplate;
    }

    @Nullable AttributesDefaults getAttributesDefaults() {
        return myAttributesDefaults;
    }

    /**
     * @return why the template cannot be read, there is nothing to create from it then
     */
    @Nullable FileTemplateParseException getParseError() {
        return myParseError;
    }

    boolean isAskFileName() {
        return myAskFileName;
    }

    /**
     * @return the attributes which have no value, without the name of the file
     */
    List<String> getUnsetAttributes() {
        return myUnsetAttributes;
    }

    boolean hasSomethingToAsk() {
        return myAskFileName || !myUnsetAttributes.isEmpty();
    }

    /**
     * @param fileName   {@code null} when it was not asked for, with directories which are created when there are none
     * @param attributes what was entered for the {@link #getUnsetAttributes() unset attributes}
     */
    @RequiredUIAccess
    @Nullable PsiElement createElement(@Nullable String fileName, Map<String, String> attributes) throws Exception {
        String newName = fileName;
        PsiDirectory directory = myDirectory;
        if (fileName != null) {
            CreateFileAction.MkDirs mkDirs = WriteAction.compute(() -> new CreateFileAction.MkDirs(fileName, myDirectory));
            newName = mkDirs.newName;
            directory = mkDirs.directory;
        }

        Map<String, Object> properties = new HashMap<>(myProperties);
        properties.putAll(attributes);
        return FileTemplateUtil.createFromTemplate(myTemplate, newName, properties, directory);
    }

    MessageBoxBuilder<@Nullable Object> createErrorBox(Exception e) {
        LOG.info(e);
        return MessageBoxes.okError(getErrorText(e.getMessage())).title(FileTemplateUtil.findHandler(myTemplate).getErrorMessage());
    }

    private LocalizeValue getErrorText(@Nullable String message) {
        String text = message == null ? IdeLocalize.unknownError().get() : message;
        if (text.startsWith(IO_EXCEPTION_PREFIX)) {
            return LocalizeValue.of(text.substring(IO_EXCEPTION_PREFIX.length()));
        }
        if (text.contains("File already exists")) {
            return LocalizeValue.of(text);
        }
        return IdeLocalize.errorUnableToParseTemplateMessage(myTemplate.getName(), text);
    }
}
