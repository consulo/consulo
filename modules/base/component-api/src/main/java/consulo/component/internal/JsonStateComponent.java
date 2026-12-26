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
package consulo.component.internal;

import consulo.component.persist.PersistentStateComponent;
import org.jdom.Element;

/**
 * A component whose state is written as JSON only. The class of the state is annotated by
 * {@link com.dslplatform.json.CompiledJson}, neither saving nor finding out what has changed uses reflection.
 * <p>
 * XML is only read, by {@link #readXmlState}: a file of an older version stays as it is until the state differs from what
 * the file says, then it is replaced by a JSON one. The file may not be shared with components which can only be written as XML.
 *
 * @author VISTALL
 * @since 2026-12-26
 */
public interface JsonStateComponent<T> extends PersistentStateComponent<T> {
    /**
     * Reads the state written as XML by an older version. Called for loading and once more for every save until the file is
     * replaced, so it must not change the component.
     *
     * @param element the element of the component, a copy
     */
    T readXmlState(Element element);
}
