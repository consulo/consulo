/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.component.persist.scheme;

import consulo.util.lang.function.ThrowingFunction;
import org.jspecify.annotations.Nullable;
import org.jdom.Element;

import java.io.File;
import java.net.URL;
import java.util.Collection;
import java.util.List;

public abstract class SchemeManager<T, E extends ExternalizableScheme> {
    public abstract Collection<E> loadSchemes();

    public abstract void addNewScheme(T scheme, boolean replaceExisting);

    /**
     * @param schemes all there are from now on, the files of the others are deleted by the next save
     */
    public abstract void setSchemes(Collection<? extends T> schemes);

    public abstract List<T> getAllSchemes();

    public abstract @Nullable T findSchemeByName(String schemeName);

    public abstract void save();

    public abstract void setCurrentSchemeName(@Nullable String schemeName);

    public abstract @Nullable T getCurrentScheme();

    public abstract void removeScheme(T scheme);

    public abstract Collection<String> getAllSchemeNames();

    public abstract File getRootDirectory();

    public void loadBundledScheme(URL requestor, ThrowingFunction<Element, T, Throwable> converter) {
    }
}
