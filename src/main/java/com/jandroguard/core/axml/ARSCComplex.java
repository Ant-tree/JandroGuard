package com.jandroguard.core.axml;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a ResTable_map_entry (complex resource entry).
 *
 * Contains a set of {name: value} mappings (ResTable_map items).
 * Each item has a ResTable_ref (uint32) and a Res_value (ARSCResStringPoolRef).
 *
 * See ResourceTypes.h#1485 and #1498
 */
public class ARSCComplex {

    private final int start;
    private final int idParent;
    private final int count;
    private final List<MapItem> items;

    public ARSCComplex(ByteBuffer buf, int expectedEndOfChunk, PackageContext parent) {
        buf.order(ByteOrder.LITTLE_ENDIAN);
        this.start = buf.position();

        this.idParent = buf.getInt();
        this.count = buf.getInt();

        this.items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (buf.position() + 4 > expectedEndOfChunk) {
                break;
            }
            int ref = buf.getInt();
            ARSCResStringPoolRef value = new ARSCResStringPoolRef(buf, parent);
            items.add(new MapItem(ref, value));
        }
    }

    public int getIdParent() { return idParent; }
    public int getCount() { return count; }
    public List<MapItem> getItems() { return items; }

    /**
     * A single ResTable_map: reference + value.
     */
    public static class MapItem {
        private final int ref;
        private final ARSCResStringPoolRef value;

        public MapItem(int ref, ARSCResStringPoolRef value) {
            this.ref = ref;
            this.value = value;
        }

        public int ref() {
            return ref;
        }

        public ARSCResStringPoolRef value() {
            return value;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MapItem)) return false;
            MapItem mapItem = (MapItem) o;
            return ref == mapItem.ref && java.util.Objects.equals(value, mapItem.value);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(ref, value);
        }

        @Override
        public String toString() {
            return "MapItem(ref=" + ref + ", value=" + value + ")";
        }
    }

    @Override
    public String toString() {
        return String.format("<ARSCComplex idx=0x%08x parent=0x%08x count=%d>",
                start, idParent, count);
    }
}
