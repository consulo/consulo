// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.codeEditor.internal.zombie;

import consulo.ui.image.Image;
import consulo.ui.image.ImageKey;
import org.jspecify.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public abstract class AbstractNecromancy<Z extends Zombie> implements Necromancy<Z> {
    protected interface Writer<T> {
        void write(DataOutput output, T value) throws IOException;
    }

    protected interface Reader<T> {
        T read(DataInput input) throws IOException;
    }

    private final int mySpellLevel;

    protected AbstractNecromancy(int spellLevel) {
        mySpellLevel = spellLevel;
    }

    protected abstract void writeZombie(DataOutput output, Z zombie) throws IOException;

    protected abstract Z readZombie(DataInput input) throws IOException;

    @Override
    public final int spellLevel() {
        return mySpellLevel;
    }

    @Override
    public final void buryZombie(DataOutput grave, Z zombie) throws IOException {
        writeZombie(grave, zombie);
    }

    @Override
    public final Z exhumeZombie(DataInput grave) throws IOException {
        return readZombie(grave);
    }

    protected static void writeInt(DataOutput output, int value) throws IOException {
        output.writeInt(value);
    }

    protected static int readInt(DataInput input) throws IOException {
        return input.readInt();
    }

    protected static void writeLong(DataOutput output, long value) throws IOException {
        output.writeLong(value);
    }

    protected static long readLong(DataInput input) throws IOException {
        return input.readLong();
    }

    protected static void writeString(DataOutput output, String value) throws IOException {
        output.writeInt(value.length());
        output.writeChars(value);
    }

    protected static String readString(DataInput input) throws IOException {
        int length = input.readInt();
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = input.readChar();
        }
        return new String(chars);
    }

    protected static void writeBool(DataOutput output, boolean value) throws IOException {
        output.writeBoolean(value);
    }

    protected static boolean readBool(DataInput input) throws IOException {
        return input.readBoolean();
    }

    protected static void writeIntOrNull(DataOutput output, @Nullable Integer value) throws IOException {
        writeNullable(output, value, AbstractNecromancy::writeInt);
    }

    protected static @Nullable Integer readIntOrNull(DataInput input) throws IOException {
        return readNullable(input, AbstractNecromancy::readInt);
    }

    protected static void writeLongOrNull(DataOutput output, @Nullable Long value) throws IOException {
        writeNullable(output, value, AbstractNecromancy::writeLong);
    }

    protected static @Nullable Long readLongOrNull(DataInput input) throws IOException {
        return readNullable(input, AbstractNecromancy::readLong);
    }

    protected static void writeStringOrNull(DataOutput output, @Nullable String value) throws IOException {
        writeNullable(output, value, AbstractNecromancy::writeString);
    }

    protected static @Nullable String readStringOrNull(DataInput input) throws IOException {
        return readNullable(input, AbstractNecromancy::readString);
    }

    protected static <T> void writeNullable(DataOutput output, @Nullable T value, Writer<T> write) throws IOException {
        if (value == null) {
            writeBool(output, false);
        }
        else {
            writeBool(output, true);
            write.write(output, value);
        }
    }

    protected static <T> @Nullable T readNullable(DataInput input, Reader<T> read) throws IOException {
        if (readBool(input)) {
            return read.read(input);
        }
        else {
            return null;
        }
    }

    protected static <T> void writeList(DataOutput output, List<T> list, Writer<T> write) throws IOException {
        writeInt(output, list.size());
        for (T value : list) {
            write.write(output, value);
        }
    }

    protected static <T> List<T> readList(DataInput input, Reader<T> read) throws IOException {
        int size = readInt(input);
        if (size == 0) {
            return List.of();
        }
        List<T> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(read.read(input));
        }
        return list;
    }

    /**
     * Writes the image when it is an image of an icon library, such image is found again by its group and id.
     * An image which is made at runtime, a layered one for example, is written as no image.
     */
    protected static void writeImageOrNull(DataOutput output, @Nullable Image image) throws IOException {
        if (image instanceof ImageKey imageKey) {
            writeBool(output, true);
            writeString(output, imageKey.getGroupId());
            writeString(output, imageKey.getImageId());
            writeInt(output, imageKey.getWidth());
            writeInt(output, imageKey.getHeight());
        }
        else {
            writeBool(output, false);
        }
    }

    protected static @Nullable Image readImageOrNull(DataInput input) throws IOException {
        if (!readBool(input)) {
            return null;
        }
        String groupId = readString(input);
        String imageId = readString(input);
        int width = readInt(input);
        int height = readInt(input);
        return ImageKey.of(groupId, imageId, width, height);
    }

    protected static <E extends Enum<E>> void writeEnum(DataOutput output, E value) throws IOException {
        writeInt(output, value.ordinal());
    }

    protected static <E extends Enum<E>> E readEnum(DataInput input, Class<E> enumClass) throws IOException {
        int ordinal = readInt(input);
        E[] values = enumClass.getEnumConstants();
        if (0 <= ordinal && ordinal < values.length) {
            return values[ordinal];
        }
        throw new IOException("Invalid ordinal " + ordinal + " for enum " + enumClass + " with " + values.length + " values");
    }
}
