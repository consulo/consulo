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
package consulo.it.template;

import consulo.component.extension.ExtensionPoint;
import consulo.component.extension.ExtensionPointCacheKey;
import consulo.language.editor.internal.TemplateContextTypes;
import consulo.language.editor.template.context.BaseTemplateContextType;
import consulo.language.editor.template.context.TemplateActionContext;
import consulo.language.editor.template.context.TemplateContextType;
import consulo.localize.LocalizeValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-29
 */
public class TemplateContextTypesTest {
    private static class Generic extends BaseTemplateContextType {
        private Generic() {
            super("generic", LocalizeValue.empty(), null);
        }

        @Override
        public boolean isInContext(TemplateActionContext templateActionContext) {
            return false;
        }
    }

    private static class Postfix extends Generic {
    }

    private static class RegisteredGeneric extends Generic {
    }

    private static class RegisteredPostfix extends Postfix {
    }

    private record Contexts(List<TemplateContextType> getExtensionList) implements ExtensionPoint<TemplateContextType> {
        @Override
        public Class<TemplateContextType> getExtensionClass() {
            return TemplateContextType.class;
        }

        @Override
        public <K> K getOrBuildCache(ExtensionPointCacheKey<TemplateContextType, K> key) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long getModificationCount() {
            return 0;
        }
    }

    @Test
    public void childIsNotTakenForItsParent() {
        Generic generic = new Generic();
        Postfix postfix = new Postfix();
        Contexts contexts = new Contexts(List.of(postfix, generic));
        assertThat(TemplateContextTypes.find(contexts, Generic.class)).isSameAs(generic);
        assertThat(TemplateContextTypes.find(contexts, Postfix.class)).isSameAs(postfix);
    }

    @Test
    public void registeredSubclassIsFound() {
        Generic generic = new RegisteredGeneric();
        Postfix postfix = new RegisteredPostfix();
        Contexts contexts = new Contexts(List.of(postfix, generic));
        assertThat(TemplateContextTypes.find(contexts, Generic.class)).isSameAs(generic);
        assertThat(TemplateContextTypes.find(contexts, Postfix.class)).isSameAs(postfix);
        assertThat(TemplateContextTypes.find(new Contexts(List.of()), Generic.class)).isNull();
    }
}
