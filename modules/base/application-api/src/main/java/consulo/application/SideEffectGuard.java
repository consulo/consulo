// Copyright 2000-2023 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package consulo.application;

import consulo.util.lang.ControlFlowException;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.function.Supplier;

/**
 * Lets a computation declare which side effects it is allowed to produce. The set of allowed effects is bound to the thread
 * which runs the computation; code which produces an effect asks {@link #checkSideEffectAllowed(EffectType)} first.
 * Outside of such a computation every effect is allowed.
 */
public final class SideEffectGuard {
    private static final EnumSet<EffectType> NO_EFFECTS = EnumSet.noneOf(EffectType.class);

    private static final ThreadLocal<EnumSet<EffectType>> ALLOWED_SIDE_EFFECTS = new ThreadLocal<>();

    private SideEffectGuard() {
    }

    public static void checkSideEffectAllowed(EffectType effectType) {
        if (!isAllowed(effectType)) {
            throw new SideEffectNotAllowedException(effectType);
        }
    }

    public static <T extends @Nullable Object> T computeWithoutSideEffects(Supplier<T> action) {
        return computeWithAllowedSideEffectsBlocking(NO_EFFECTS, action);
    }

    public static <T extends @Nullable Object> T computeWithAllowedSideEffectsBlocking(EnumSet<EffectType> effects, Supplier<T> action) {
        EnumSet<EffectType> previous = ALLOWED_SIDE_EFFECTS.get();
        ALLOWED_SIDE_EFFECTS.set(effects);
        try {
            return action.get();
        }
        finally {
            if (previous == null) {
                ALLOWED_SIDE_EFFECTS.remove();
            }
            else {
                ALLOWED_SIDE_EFFECTS.set(previous);
            }
        }
    }

    private static boolean isAllowed(EffectType effectType) {
        EnumSet<EffectType> sideEffects = ALLOWED_SIDE_EFFECTS.get();
        return sideEffects == null || sideEffects.contains(effectType);
    }

    public static final class SideEffectNotAllowedException extends IllegalStateException implements ControlFlowException {
        public SideEffectNotAllowedException(EffectType effectType) {
            super("Side effect not allowed: " + effectType.name());
        }
    }

    public enum EffectType {
        /**
         * Change project model
         */
        PROJECT_MODEL,

        /**
         * Change settings
         */
        SETTINGS,

        /**
         * Execute an external process
         */
        EXEC,

        /**
         * Spawn an action in a UI thread
         */
        INVOKE_LATER,
    }
}
