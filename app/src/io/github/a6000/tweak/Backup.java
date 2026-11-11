package io.github.a6000.tweak;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Camera settings in Backup.bin. Ported from OpenMemories-Platform api/backup.cpp (MIT, ma1co). */
public class Backup {
    public static final int ATTR_READ_ONLY = 1;
    private static final int PRESET_OFFSET_VERSION = 0x0c;
    private static final int PRESET_OFFSET_REGION = 0xc0;

    /** One or more consecutive backup ids of the same size, read and written as one value. */
    public static class Property {
        private final int[] ids;
        private final int itemSize;

        public Property(int id, int size) {
            this(id, 1, size);
        }

        public Property(int firstId, int count, int itemSize) {
            ids = new int[count];
            for (int i = 0; i < count; i++)
                ids[i] = firstId + i;
            this.itemSize = itemSize;
        }

        public boolean isValid() {
            for (int id : ids) {
                if (Native.backupGetSize(id) != itemSize)
                    return false;
            }
            return true;
        }

        public int getAttribute() {
            return Native.backupGetAttribute(ids[0]);
        }

        public byte[] read() throws NativeException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int id : ids) {
                byte[] v = Native.backupRead(id);
                if (v.length != itemSize)
                    throw new NativeException(String.format("Backup property %08x has size %d, expected %d", id, v.length, itemSize));
                out.write(v, 0, v.length);
            }
            return out.toByteArray();
        }

        public void write(byte[] value) throws NativeException {
            if (value.length != ids.length * itemSize)
                throw new NativeException("Wrong value size");
            for (int i = 0; i < ids.length; i++)
                Native.backupWrite(ids[i], Arrays.copyOfRange(value, i * itemSize, (i + 1) * itemSize));
        }

        public String readString() throws NativeException {
            byte[] v = read();
            int n = 0;
            while (n < v.length && v[n] != 0)
                n++;
            return new String(v, 0, n);
        }

        public String readHex() throws NativeException {
            StringBuilder sb = new StringBuilder();
            for (byte b : read())
                sb.append(String.format("%02x", b & 0xff));
            String s = sb.toString().replaceFirst("^0+", "");
            return s.isEmpty() ? "0" : s;
        }
    }

    public static final Property ANDROID_PLATFORM_VERSION = new Property(0x01660024, 8);
    public static final Property MODEL_NAME = new Property(0x003e0005, 16);
    public static final Property SERIAL_NUMBER = new Property(0x00e70003, 4);
    public static final Property REC_LIMIT = new Property(0x003c0373, 3, 1);// h, m, s
    public static final Property REC_LIMIT_4K = new Property(0x003c04b6, 2);
    public static final Property PAL_NTSC_SELECTOR = new Property(0x01070148, 1);
    public static final int NUM_LANGS = 35;
    public static final Property LANGUAGE = new Property(0x010d008f, NUM_LANGS, 1);

    /** A read-only test property: writing it back fails only while protection is on. */
    public static boolean isProtected() throws NativeException {
        Property test = new Property(0x010d008f, 1);
        if (!test.isValid())
            throw new NativeException("Backup protection test property not found");
        if ((test.getAttribute() & ATTR_READ_ONLY) == 0)
            throw new NativeException("Backup protection test property not read-only");
        byte[] value = test.read();
        try {
            test.write(value);
            return false;
        } catch (NativeProtectionException e) {
            return true;
        }
    }

    public static byte[] readPresetData() throws NativeException {
        byte[] data = Native.backupReadPresetData();
        if (data.length < 0x100)
            throw new NativeException("Wrong backup data size: " + data.length);
        String version = cString(data, PRESET_OFFSET_VERSION);
        if (!version.equals("BK2") && !version.equals("BK3") && !version.equals("BK4"))
            throw new NativeException("Unsupported backup version: " + version);
        return data;
    }

    /** E.g. "ILCE-6000_CE". */
    public static String getRegion() throws NativeException {
        return cString(readPresetData(), PRESET_OFFSET_REGION);
    }

    private static String cString(byte[] data, int offset) {
        int end = offset;
        while (end < data.length && data[end] != 0)
            end++;
        return new String(data, offset, end - offset);
    }
}
