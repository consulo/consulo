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
package consulo.language.inject.advanced;

import consulo.localize.LocalizeValue;
import consulo.ui.image.Image;

import java.util.function.Supplier;

/**
 * A kind of injections the user can add in the settings.
 *
 * @param factory makes a new injection of the kind, to be filled by the user
 *
 * @author VISTALL
 * @since 2026-12-28
 */
public record InjectionTemplate(LocalizeValue name, Image icon, Supplier<BaseInjection> factory) {
}
