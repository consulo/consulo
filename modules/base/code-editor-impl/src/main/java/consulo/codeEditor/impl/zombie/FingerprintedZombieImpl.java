// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.impl.zombie;

import consulo.codeEditor.internal.zombie.*;
import com.dynatrace.hash4j.hashing.Hashing;
import consulo.index.io.data.DataExternalizer;
import consulo.index.io.data.DataInputOutputUtil;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

public record FingerprintedZombieImpl<Z extends Zombie>(long fingerprint, Z zombie) implements FingerprintedZombie<Z> {
    public static long captureFingerprint(CharSequence documentContent) {
        return Hashing.komihash5_0().hashCharsToLong(documentContent);
    }

    public static class Externalizer<Z extends Zombie> implements DataExternalizer<FingerprintedZombie<Z>> {
        private final Necromancy<Z> myNecromancy;

        public Externalizer(Necromancy<Z> necromancy) {
            myNecromancy = necromancy;
        }

        @Override
        public FingerprintedZombie<Z> read(DataInput input) throws IOException {
            long fingerprint = DataInputOutputUtil.readLONG(input);
            Z zombie = myNecromancy.exhumeZombie(input);
            return new FingerprintedZombieImpl<>(fingerprint, zombie);
        }

        @Override
        public void save(DataOutput output, FingerprintedZombie<Z> value) throws IOException {
            DataInputOutputUtil.writeLONG(output, value.fingerprint());
            myNecromancy.buryZombie(output, value.zombie());
        }
    }
}
