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

import consulo.execution.action.ConfigurationFromContext;
import consulo.execution.lineMarker.RunLineMarkerContributor;
import consulo.language.psi.PsiElement;

/**
 * A place of a file from which something can be run: the element a run marker stands at, what the marker offers, and
 * the configuration it runs.
 *
 * @param line the line of the document, counted from 0
 *
 * @author VISTALL
 * @since 2026-11-30
 */
public record RunPoint(int line, PsiElement element, RunLineMarkerContributor.Info info, ConfigurationFromContext configuration) {
}
