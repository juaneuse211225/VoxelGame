package com.juaneuse.voxel.engine.world;

import java.util.HashMap;
import java.util.Map;

import static com.juaneuse.voxel.engine.world.ChunkCoordinates.SIZE;

/** Sparse session overrides, keyed by column and packed column-local cell. */
final class ChunkEditStore {
    private final Map<ChunkColumnPos, Map<Long, Short>> columns = new HashMap<>();

    void record(ChunkColumnPos column, int x, int y, int z, byte previous, byte id) {
        long key = ((long) y * SIZE + z) * SIZE + x;
        var edits = columns.computeIfAbsent(column, ignored -> new HashMap<>());
        Short existing = edits.get(key);
        byte original = existing == null ? previous : existing.byteValue();
        if (id == original) {
            edits.remove(key);
            if (edits.isEmpty()) {
                columns.remove(column);
            }
        } else {
            edits.put(key, encode(original, id));
        }
    }

    void restore(ChunkColumn column) {
        var edits = columns.get(column.position());
        if (edits == null) {
            return;
        }
        for (var entry : edits.entrySet()) {
            long key = entry.getKey();
            int x = (int) (key % SIZE);
            int z = (int) (key / SIZE % SIZE);
            int y = (int) (key / (SIZE * SIZE));
            byte id = (byte) (entry.getValue() >>> Byte.SIZE);
            byte original = column.read(x, y, z);
            column.write(x, y, z, id);
            // Use the supplied data as the baseline if the caller reinstalls a different source.
            entry.setValue(encode(original, id));
        }
    }

    long size() {
        long count = 0;
        for (var edits : columns.values()) {
            count += edits.size();
        }
        return count;
    }

    private static short encode(byte original, byte id) {
        return (short) ((Byte.toUnsignedInt(id) << Byte.SIZE) | Byte.toUnsignedInt(original));
    }
}
