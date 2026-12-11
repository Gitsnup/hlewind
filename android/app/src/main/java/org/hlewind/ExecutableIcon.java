package org.hlewind;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the icon of a Windows 3.x (NE) executable straight out of the file.
 *
 * The icon lives in two resources: an RT_GROUP_ICON (type 14) that lists the
 * available sizes, and one RT_ICON (type 3) per size. Each RT_ICON holds a
 * bitmap-image header, a colour table and the mask, so it is decoded here into
 * plain ARGB pixels. The decoding part uses no Android class and is testable
 * on the Java VM.
 */
final class ExecutableIcon {

    /** Decoded icon: pixels are 32-bit ARGB, row 0 is the top row. */
    static final class Pixels {
        final int width;
        final int height;
        final int[] argb;

        Pixels(int width, int height, int[] argb) {
            this.width = width;
            this.height = height;
            this.argb = argb;
        }
    }

    private static final int RT_ICON = 3;
    private static final int RT_GROUP_ICON = 14;

    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    private ExecutableIcon() {}

    /** Returns a scaled icon for this program, or null when it has none. */
    static Bitmap load(Context context, Programs.Entry entry, int sizePx) {
        File file = entry.file();
        String key = file.getAbsolutePath() + "@" + sizePx;
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Bitmap bitmap = null;
        try {
            Pixels icon = read(file);
            if (icon != null) {
                Bitmap raw = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ARGB_8888);
                raw.setPixels(icon.argb, 0, icon.width, 0, 0, icon.width, icon.height);
                bitmap = sizePx > 0 && sizePx != icon.width
                        ? Bitmap.createScaledBitmap(raw, sizePx, sizePx, false)
                        : raw;
            }
        } catch (Exception | OutOfMemoryError ignored) {
            bitmap = null;
        }
        CACHE.put(key, bitmap);
        return bitmap;
    }

    /** Reads the first icon of the file, or null when there is none. */
    static Pixels read(File file) throws IOException {
        byte[] data;
        try (InputStream in = new FileInputStream(file)) {
            long length = file.length();
            if (length <= 0 || length > 32 * 1024 * 1024L) return null;
            data = new byte[(int) length];
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n <= 0) break;
                read += n;
            }
            if (read < data.length) return null;
        }
        return decode(data);
    }

    /* ------------------------------------------------------------ NE layout */

    private static final class Resource {
        final int type;
        final int id;       /* low 15 bits of the resource name */
        final boolean idIsNumber;
        final int offset;   /* byte offset from the start of the file */
        final int length;

        Resource(int type, int id, boolean idIsNumber, int offset, int length) {
            this.type = type;
            this.id = id;
            this.idIsNumber = idIsNumber;
            this.offset = offset;
            this.length = length;
        }
    }

    private static int u8(byte[] d, int o) {
        return o >= 0 && o < d.length ? d[o] & 0xFF : 0;
    }

    private static int u16(byte[] d, int o) {
        return u8(d, o) | (u8(d, o + 1) << 8);
    }

    private static int s32(byte[] d, int o) {
        return u8(d, o) | (u8(d, o + 1) << 8) | (u8(d, o + 2) << 16) | (u8(d, o + 3) << 24);
    }

    /** Walks the NE resource table and returns every resource in it. */
    private static List<Resource> resources(byte[] d, int ne, int end) {
        List<Resource> out = new ArrayList<>();
        int table = ne + u16(d, ne + 0x24);
        if (table + 2 >= end) return out;
        int shift = u16(d, table) & 0x0F;
        int p = table + 2;
        while (p + 8 <= end) {
            int type = u16(d, p);
            if (type == 0) break;
            int count = u16(d, p + 2);
            p += 8;
            for (int i = 0; i < count && p + 12 <= end; i++, p += 12) {
                int name = u16(d, p + 6);
                int offset = u16(d, p) << shift;
                int length = u16(d, p + 2) << shift;
                if (offset <= 0 || length <= 0 || offset + length > d.length) continue;
                out.add(new Resource(type & 0x7FFF, name & 0x7FFF, (name & 0x8000) != 0,
                        offset, length));
            }
        }
        return out;
    }

    /* ----------------------------------------------------------- decoding */

    /** Decodes the first icon in an NE file image, or null when it has none. */
    static Pixels decode(byte[] d) {
        if (d == null || d.length < 0x40) return null;
        if (u8(d, 0) != 'M' || u8(d, 1) != 'Z') return null;
        int ne = s32(d, 0x3C);
        if (ne <= 0 || ne + 0x40 > d.length) return null;
        if (u8(d, ne) != 'N' || u8(d, ne + 1) != 'E') return null;

        List<Resource> res = resources(d, ne, d.length);

        Resource group = null;
        for (Resource r : res) {
            if (r.type == RT_GROUP_ICON) {
                group = r;
                break;
            }
        }
        if (group == null || group.length < 6) return null;

        int count = u16(d, group.offset + 4) & 0x00FF;
        int bestId = -1;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            int e = group.offset + 6 + i * 14;
            if (e + 14 > group.offset + group.length || e + 14 > d.length) break;
            int width = u8(d, e);
            int bitCount = u16(d, e + 6);
            int id = u16(d, e + 12) & 0x7FFF;
            /* Prefer more colours, then a larger image. */
            int score = bitCount * 1000 + width;
            if (score > bestScore) {
                bestScore = score;
                bestId = id;
            }
        }
        if (bestId < 0) return null;

        Resource icon = null;
        for (Resource r : res) {
            if (r.type == RT_ICON && r.idIsNumber && r.id == bestId) {
                icon = r;
                break;
            }
        }
        if (icon == null) {
            for (Resource r : res) {
                if (r.type == RT_ICON) {
                    icon = r;
                    break;
                }
            }
        }
        if (icon == null) return null;
        return decodeIcon(d, icon.offset, icon.length);
    }

    /** Turns one RT_ICON bitmap (header, palette, XOR bits, AND mask) to ARGB. */
    static Pixels decodeIcon(byte[] d, int base, int length) {
        int end = Math.min(base + length, d.length);
        if (base < 0 || base + 40 > end) return null;
        int headerSize = s32(d, base);
        if (headerSize < 40 || base + headerSize > end) return null;
        int width = s32(d, base + 4);
        int doubled = s32(d, base + 8);
        int height = Math.abs(doubled) / 2;
        boolean topDown = doubled < 0;
        int bitCount = u16(d, base + 14);
        int compression = s32(d, base + 16);
        if (width <= 0 || height <= 0 || width > 512 || height > 512) return null;
        if (compression != 0) return null;
        if (bitCount != 1 && bitCount != 4 && bitCount != 8 && bitCount != 24 && bitCount != 32) {
            return null;
        }

        int colors = 1 << bitCount;
        if (bitCount >= 24) colors = 0;
        int palette = base + headerSize;
        int xorStart = palette + colors * 4;
        int xorStride = ((width * bitCount + 31) / 32) * 4;
        int xorBytes = xorStride * height;
        int andStart = xorStart + xorBytes;
        int andStride = ((width + 31) / 32) * 4;
        if (xorStart > end || andStart > end) return null;

        int[] argb = new int[width * height];
        for (int y = 0; y < height; y++) {
            int srcRow = topDown ? y : height - 1 - y;
            int row = xorStart + srcRow * xorStride;
            int andRow = andStart + srcRow * andStride;
            for (int x = 0; x < width; x++) {
                int color;
                if (bitCount == 24) {
                    int o = row + x * 3;
                    color = 0xFF000000 | (u8(d, o + 2) << 16) | (u8(d, o + 1) << 8) | u8(d, o);
                } else if (bitCount == 32) {
                    int o = row + x * 4;
                    color = 0xFF000000 | (u8(d, o + 2) << 16) | (u8(d, o + 1) << 8) | u8(d, o);
                } else {
                    int bitsPerByte = 8 / bitCount;
                    int o = row + x / bitsPerByte;
                    int shift = (bitsPerByte - 1 - (x % bitsPerByte)) * bitCount;
                    int index = (u8(d, o) >> shift) & (colors - 1);
                    int p = palette + index * 4;
                    color = 0xFF000000 | (u8(d, p + 2) << 16) | (u8(d, p + 1) << 8) | u8(d, p);
                }
                /* A set mask bit means "show what is behind": transparent. */
                if (andStart + andStride * height <= end) {
                    int mask = u8(d, andRow + x / 8) & (0x80 >> (x % 8));
                    if (mask != 0) color = 0;
                }
                argb[y * width + x] = color;
            }
        }
        return new Pixels(width, height, argb);
    }
}
