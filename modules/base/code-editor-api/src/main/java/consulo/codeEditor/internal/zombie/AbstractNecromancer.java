// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

/**
 * Abstract class representing {@link Necromancer} who can manage zombies.
 * <p>
 * See {@link Zombie}
 */
public abstract class AbstractNecromancer<Z extends Zombie> implements Necromancer<Z> {
    private final String myName;

    protected AbstractNecromancer(String name) {
        myName = name;
    }

    @Override
    public final String name() {
        return myName;
    }

    @Override
    public String toString() {
        return "Necromancer[name=" + myName + "]";
    }
}
