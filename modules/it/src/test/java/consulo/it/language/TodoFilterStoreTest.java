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
package consulo.it.language;

import consulo.it.HeadlessApplicationExtension;
import consulo.language.editor.todo.TodoAttributesUtil;
import consulo.language.editor.todo.TodoFilter;
import consulo.language.psi.search.TodoPattern;
import org.jdom.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author VISTALL
 * @since 2026-12-26
 */
@ExtendWith(HeadlessApplicationExtension.class)
public class TodoFilterStoreTest {
    @Test
    public void storedFilterKeepsOnlyItsOwnPatterns() {
        TodoPattern todo = new TodoPattern("\\btodo\\b.*", TodoAttributesUtil.createDefault(), false);
        TodoPattern fixme = new TodoPattern("\\bfixme\\b.*", TodoAttributesUtil.createDefault(), true);
        TodoPattern[] patterns = {todo, fixme};

        TodoFilter filter = new TodoFilter();
        filter.setName("only fixme");
        filter.addTodoPattern(fixme);

        Element element = new Element("filter");
        filter.writeExternal(element, patterns);

        TodoFilter restored = new TodoFilter();
        restored.readExternal(element, patterns);

        assertThat(restored).isEqualTo(filter);
        assertThat(restored.contains(todo)).isFalse();
    }
}
