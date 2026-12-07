// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

/**
 * Fingerprint is generated from document content and helps to determine
 * whether the zombie is still actual for the particular editor
 */
public interface FingerprintedZombie<Z extends Zombie> {
    long fingerprint();

    Z zombie();
}
