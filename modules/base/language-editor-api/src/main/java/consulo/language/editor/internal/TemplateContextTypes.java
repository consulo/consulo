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
package consulo.language.editor.internal;

import consulo.component.extension.ExtensionPoint;
import consulo.language.editor.template.context.TemplateContextType;
import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-29
 */
public final class TemplateContextTypes {
    private TemplateContextTypes() {
    }

    /**
     * A context can extend the class of another one, and a plugin can register a subclass of the class which is asked for. So the
     * registered context which is the nearest to that class is taken, the first instance of it could be any of its children.
     */
    public static @Nullable TemplateContextType find(
        ExtensionPoint<TemplateContextType> extensionPoint,
        Class<? extends TemplateContextType> contextClass
    ) {
        TemplateContextType nearest = null;
        int nearestDistance = Integer.MAX_VALUE;
        for (TemplateContextType contextType : extensionPoint.getExtensionList()) {
            if (contextClass.isInstance(contextType)) {
                int distance = getDistance(contextType.getClass(), contextClass);
                if (distance < nearestDistance) {
                    nearest = contextType;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private static int getDistance(Class<?> contextClass, Class<?> baseClass) {
        int distance = 0;
        for (Class<?> c = contextClass; c != null && c != baseClass; c = c.getSuperclass()) {
            distance++;
        }
        return distance;
    }
}
