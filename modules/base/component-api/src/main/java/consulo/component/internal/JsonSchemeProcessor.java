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

import consulo.component.persist.scheme.BaseSchemeProcessor;
import consulo.component.persist.scheme.ExternalizableScheme;
import org.jdom.Document;
import org.jdom.Element;
import org.jdom.Parent;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Schemes kept in {@code .json} files. The class of the state is annotated by {@link com.dslplatform.json.CompiledJson}.
 * <p>
 * A file of an older version, see {@link #getOldExtensions}, is read by {@link #readXmlState} and stays as it is until its scheme
 * changes, then it is replaced by a {@code .json} one.
 *
 * @param <S> the state of a scheme
 * @author VISTALL
 * @since 2026-12-26
 */
public abstract class JsonSchemeProcessor<T, E extends ExternalizableScheme, S> extends BaseSchemeProcessor<T, E> {
    public static final String JSON_EXTENSION = ".json";

    public abstract Class<S> getStateClass();

    /**
     * @return the extensions of the files older versions wrote, the newer one first
     */
    public List<String> getOldExtensions() {
        return List.of(".xml");
    }

    /**
     * @return the scheme, {@code null} if the state is not one
     */
    public abstract @Nullable E readState(S state);

    /**
     * @return what is written into the file of the scheme, {@code null} if there is nothing to keep, its file is deleted then
     */
    public abstract @Nullable S writeState(E scheme);

    /**
     * Reads the state written as XML by an older version.
     */
    public abstract S readXmlState(Element element);

    @Override
    public final @Nullable E readScheme(Element element) {
        return readState(readXmlState(element));
    }

    @Override
    public final @Nullable E readScheme(Element element, boolean duringLoad) {
        return readScheme(element);
    }

    @Override
    public final E readScheme(Document schemeContent) {
        throw new UnsupportedOperationException("Read as an element");
    }

    @Override
    public final Parent writeScheme(E scheme) {
        throw new UnsupportedOperationException("Written as json");
    }

    @Override
    public final String getSchemeExtension() {
        return JSON_EXTENSION;
    }

    @Override
    public final boolean isUpgradeNeeded() {
        return true;
    }
}
