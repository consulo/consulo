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
package consulo.ide.impl.idea.application.options.codeStyle;

import consulo.component.persist.scheme.SchemeImportException;
import consulo.component.persist.scheme.SchemeImporter;
import consulo.fileChooser.FileChooser;
import consulo.fileChooser.FileChooserDescriptor;
import consulo.language.codeStyle.CodeStyleScheme;
import consulo.language.codeStyle.impl.internal.CodeStyleSchemesModelImpl;
import consulo.language.codeStyle.localize.CodeStyleLocalize;
import consulo.logging.Logger;
import consulo.ui.InputBoxBuilder;
import consulo.ui.MessageBoxes;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.impl.internal.scheme.SchemeBar;
import consulo.virtualFileSystem.VirtualFile;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

/**
 * Makes a new scheme from a file of another tool.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
final class CodeStyleSchemeImport {
    private static final Logger LOG = Logger.getInstance(CodeStyleSchemeImport.class);

    private final CodeStyleSchemesModelImpl myModel;
    private final SchemeBar<CodeStyleScheme> myBar;
    private final SchemeImporter<CodeStyleScheme> myImporter;

    CodeStyleSchemeImport(CodeStyleSchemesModelImpl model, SchemeBar<CodeStyleScheme> bar, SchemeImporter<CodeStyleScheme> importer) {
        myModel = model;
        myBar = bar;
        myImporter = importer;
    }

    @RequiredUIAccess
    void chooseFile() {
        FileChooserDescriptor descriptor = new FileChooserDescriptor(true, false, false, false, false, false)
            .withFileFilter(file -> myImporter.getSourceExtension().equalsIgnoreCase(file.getExtension()));

        UIAccess uiAccess = UIAccess.current();
        FileChooser.chooseFile(descriptor, myModel.getProject(), (VirtualFile) null).whenCompleteAsync((file, error) -> {
            if (error == null && file != null) {
                read(file, uiAccess);
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void read(VirtualFile file, UIAccess uiAccess) {
        CompletableFuture.supplyAsync(
            () -> {
                try {
                    return file.contentsToByteArray();
                }
                catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            },
            myModel.getProject().getApplication()::executeOnPooledThread
        ).whenCompleteAsync((content, error) -> {
            if (error != null) {
                LOG.warn("Can't read " + file.getPath(), error);
                showFailure(error);
            }
            else {
                chooseSourceScheme(file, content, uiAccess);
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void chooseSourceScheme(VirtualFile file, byte[] content, UIAccess uiAccess) {
        String[] names;
        try {
            names = myImporter.readSchemeNames(new ByteArrayInputStream(content));
        }
        catch (SchemeImportException e) {
            showFailure(e);
            return;
        }

        if (names == null || names.length == 0) {
            importScheme(content, null, file.getNameWithoutExtension());
        }
        else if (names.length == 1) {
            importScheme(content, names[0], names[0]);
        }
        else {
            InputBoxBuilder.items(Arrays.asList(names))
                .title(CodeStyleLocalize.titleImportSchemeChooser())
                .value(names[0])
                .showAsync(myBar.getComponent())
                .whenCompleteAsync((name, error) -> {
                    if (error == null && name != null) {
                        importScheme(content, name, name);
                    }
                }, uiAccess);
        }
    }

    @RequiredUIAccess
    private void importScheme(byte[] content, @Nullable String sourceName, String name) {
        CodeStyleScheme scheme = myModel.createNewScheme(myBar.createFreeName(name), null);
        try {
            myImporter.importScheme(new ByteArrayInputStream(content), sourceName, scheme);
        }
        catch (SchemeImportException e) {
            showFailure(e);
            return;
        }

        myModel.addScheme(scheme, true);
        myModel.setUsePerProjectSettings(false);
    }

    @RequiredUIAccess
    private void showFailure(Throwable error) {
        MessageBoxes.okError(CodeStyleLocalize.messageCodeStyleSchemeImportFailure(myImporter.getName(), String.valueOf(error.getMessage())))
            .title(CodeStyleLocalize.titleImportSchemeChooser())
            .showAsync(myBar.getComponent());
    }
}
