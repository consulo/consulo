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
package consulo.language.editor.refactoring.ui;

/**
 * The answer to {@link ReplacePrompt}: what to do with the occurrence on screen and the ones after it.
 *
 * @author VISTALL
 * @since 2026-12-23
 */
public enum ReplaceChoice {
    /**
     * Replace this occurrence and ask about the next one.
     */
    REPLACE,
    /**
     * Leave this occurrence and ask about the next one.
     */
    SKIP,
    /**
     * Replace this occurrence and every one after it without asking again.
     */
    ALL,
    /**
     * Leave this occurrence and stop.
     */
    CANCEL
}
