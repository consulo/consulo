/*
 * Copyright 2013-2022 consulo.io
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
package consulo.annotation.component;

/**
 * @author VISTALL
 * @since 2022-06-13
 */
public final class ComponentProfiles {
    public static final int DEFAULT = 0;

    public static final int PRODUCTION = 1 << 1;

    /**
     * Marker for AWT profile implementation, if service inside base impl code, do not conflict with unified impl
     */
    public static final int AWT = 1 << 2;

    /**
     * Marker for Unified profile implementation, used of Qt & Web
     */
    public static final int UNIFIED = 1 << 3;

    /**
     * Marker for light test implementation
     */
    public static final int LIGHT_TEST = 1 << 4;

    /**
     * Marker for sandbox instance
     */
    public static final int SANDBOX = 1 << 5;

    /**
     * Marker for integration-test instance
     */
    public static final int INTEGRATION_TEST = 1 << 6;

    /**
     * Marker for the language server frontend. It runs the unified implementations, so a binding with this profile
     * overrides the one without it: of the valid bindings of a service, the one whose profiles include all the
     * profiles of the others wins
     */
    public static final int LSP = 1 << 7;

    private ComponentProfiles() {
    }
}
