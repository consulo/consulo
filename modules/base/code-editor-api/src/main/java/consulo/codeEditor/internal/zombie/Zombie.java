// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

/**
 * Zombie is a cached state of an editor's markup (folding, highlighting, etc.) saved on disk when the editor is closed
 * and applied to the editor when it is opened again, before the real markup is computed.
 * <p>
 * Zombie should be serializable via {@link Necromancy}. Lifecycle of zombie:
 * <p>
 * closedEditor -> turnIntoZombie -> buryZombie -> exhumeZombie -> spawnZombie -> openedEditor
 * <p>
 * The entry point for implementing the zombie mechanism is {@link Necromancer}
 */
public interface Zombie {
}
