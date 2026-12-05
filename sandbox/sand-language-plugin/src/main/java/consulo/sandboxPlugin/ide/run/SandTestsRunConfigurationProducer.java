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
package consulo.sandboxPlugin.ide.run;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.component.ExtensionImpl;
import consulo.application.Application;
import consulo.execution.action.ConfigurationContext;
import consulo.execution.action.RunConfigurationProducer;
import consulo.execution.configuration.ConfigurationType;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.util.lang.ref.SimpleReference;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

/**
 * Runs the made-up test suite from a {@code *Tests.sand} file.
 *
 * @author VISTALL
 * @since 2026-12-05
 */
@ExtensionImpl
public class SandTestsRunConfigurationProducer extends RunConfigurationProducer<SandConfiguration> {
    static final String TESTS_FILE_SUFFIX = "Tests.sand";

    @Inject
    public SandTestsRunConfigurationProducer(Application application) {
        super((ConfigurationType) application.getExtensionPoint(ConfigurationType.class)
            .findExtensionOrFail(SandTestsConfigurationType.class));
    }

    @Override
    @RequiredReadAction
    protected boolean setupConfigurationFromContext(
        SandConfiguration configuration,
        ConfigurationContext context,
        SimpleReference<PsiElement> sourceElement
    ) {
        PsiFile file = findTestsFile(context);
        if (file == null) {
            return false;
        }

        configuration.setName("All tests");
        sourceElement.set(file);
        return true;
    }

    @Override
    @RequiredReadAction
    public boolean isConfigurationFromContext(SandConfiguration configuration, ConfigurationContext context) {
        return findTestsFile(context) != null && configuration.getType() instanceof SandTestsConfigurationType;
    }

    @RequiredReadAction
    private static @Nullable PsiFile findTestsFile(ConfigurationContext context) {
        PsiElement location = context.getPsiLocation();
        PsiFile file = location == null ? null : location.getContainingFile();
        return file != null && file.getName().endsWith(TESTS_FILE_SUFFIX) ? file : null;
    }
}
