// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * The spell placing zombies underground
 */
public interface Necromancy<Z extends Zombie> {
    /**
     * Serde version which should be incremented on each format change
     */
    int spellLevel();

    /**
     * Serializes and writes zombie to output
     */
    void buryZombie(DataOutput grave, Z zombie) throws IOException;

    /**
     * Reads and deserializes zombie from input
     */
    Z exhumeZombie(DataInput grave) throws IOException;
}
