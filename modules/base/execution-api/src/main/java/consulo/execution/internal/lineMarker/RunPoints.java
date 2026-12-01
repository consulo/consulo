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
package consulo.execution.internal.lineMarker;

import consulo.annotation.access.RequiredReadAction;
import consulo.document.Document;
import consulo.execution.RunManager;
import consulo.execution.RunnerAndConfigurationSettings;
import consulo.execution.action.ConfigurationContext;
import consulo.execution.action.ConfigurationFromContext;
import consulo.execution.lineMarker.RunLineMarkerContributor;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The run markers of a file as places to run from, without the gutter.
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public final class RunPoints {
    /**
     * @return a run point for each line with a run marker whose configuration can be made, in the order of the file
     */
    @RequiredReadAction
    public static List<RunPoint> collect(PsiFile file) {
        Document document = PsiDocumentManager.getInstance(file.getProject()).getDocument(file);
        if (document == null) {
            return List.of();
        }

        List<RunPoint> result = new ArrayList<>();
        Set<Integer> lines = new HashSet<>();
        for (PsiElement leaf = PsiTreeUtil.firstChild(file); leaf != null; leaf = PsiTreeUtil.nextLeaf(leaf)) {
            RunLineMarkerContributor.Info info = findInfo(leaf);
            if (info == null) {
                continue;
            }

            int line = document.getLineNumber(leaf.getTextOffset());
            if (lines.contains(line)) {
                continue;
            }

            ConfigurationFromContext configuration = findConfiguration(leaf);
            if (configuration == null) {
                continue;
            }

            lines.add(line);
            result.add(new RunPoint(line, leaf, info, configuration));
        }
        return result;
    }

    @RequiredReadAction
    public static RunLineMarkerContributor.@Nullable Info findInfo(PsiElement element) {
        for (RunLineMarkerContributor contributor : RunLineMarkerContributor.forLanguage(element.getLanguage())) {
            RunLineMarkerContributor.Info info = contributor.getInfo(element);
            if (info != null) {
                return info;
            }
        }
        return null;
    }

    /**
     * @return the configuration the element, or the nearest element around it, runs
     */
    @RequiredReadAction
    public static @Nullable ConfigurationFromContext findConfiguration(PsiElement start) {
        for (PsiElement element = start; element != null && !(element instanceof PsiFile); element = element.getParent()) {
            List<ConfigurationFromContext> configurations = new ConfigurationContext(element).getConfigurationsFromContext();
            if (configurations != null && !configurations.isEmpty()) {
                return configurations.get(0);
            }
        }
        return null;
    }

    /**
     * The configuration as one of the run manager, the way running from a marker keeps it: temporary.
     */
    @RequiredUIAccess
    public static RunnerAndConfigurationSettings addTemporary(Project project, ConfigurationFromContext configuration) {
        RunnerAndConfigurationSettings settings = configuration.getConfigurationSettings();
        settings.setTemporary(true);
        RunManager.getInstance(project).addConfiguration(settings);
        return settings;
    }

    private RunPoints() {
    }
}
