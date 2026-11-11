package io.github.a6000.tweak;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Backup.bin tweaks. Ported from OpenMemories-Platform api/tweaks.cpp (MIT, ma1co). */
public class Tweaks {
    /**
     * A switch that writes one of two known values to a backup property.
     *
     * Each backup read is a round trip to Sony's settings service (two per id), so the value is
     * read once per UI update: SwitchItem.update() calls isAvailable() first, which refreshes it.
     */
    public static class BackupTweak implements ItemActivity.SwitchItem.Adapter {
        protected final Backup.Property property;
        private final boolean checkValue;
        private final byte[] offValue;
        private final byte[] onValue;
        private byte[] value;

        public BackupTweak(Backup.Property property, boolean checkValue, byte[] offValue, byte[] onValue) {
            this.property = property;
            this.checkValue = checkValue;
            this.offValue = offValue;
            this.onValue = onValue;
        }

        protected byte[] getOffValue() throws NativeException {
            return offValue;
        }

        protected byte[] getOnValue() throws NativeException {
            return onValue;
        }

        /** The value as of the last isAvailable(). */
        protected byte[] value() throws NativeException {
            if (value == null)
                value = property.read();
            return value;
        }

        @Override
        public boolean isAvailable() {
            value = null;
            try {
                byte[] v = value();
                return !checkValue || Arrays.equals(v, getOffValue()) || Arrays.equals(v, getOnValue());
            } catch (NativeException e) {
                Logger.error("BackupTweak.isAvailable", e);
                return false;
            }
        }

        @Override
        public boolean isEnabled() {
            try {
                return Arrays.equals(value(), getOnValue());
            } catch (NativeException e) {
                Logger.error("BackupTweak.isEnabled", e);
                return false;
            }
        }

        @Override
        public void setEnabled(boolean enabled) throws NativeException {
            Logger.info("BackupTweak.setEnabled", "setting to " + enabled);
            value = null;
            property.write(enabled ? getOnValue() : getOffValue());
        }

        @Override
        public String getSummary() {
            return "";
        }
    }

    // The recording limit is converted to 90 kHz, so the theoretical limit is 13h15m21s (just
    // before a 32-bit overflow). All camcorders use 13h01m00s, so we do too.
    public static BackupTweak recLimit() {
        return new BackupTweak(Backup.REC_LIMIT, false, new byte[] {0, 29, 50}, new byte[] {13, 1, 0}) {
            @Override
            public String getSummary() {
                try {
                    byte[] v = value();
                    return String.format("%dh %02dm %02ds", v[0], v[1], v[2]);
                } catch (NativeException e) {
                    return "";
                }
            }
        };
    }

    public static BackupTweak recLimit4k() {
        return new BackupTweak(Backup.REC_LIMIT_4K, false, new byte[] {0x2c, 0x01}, new byte[] {(byte) 0xff, 0x7f}) {
            @Override
            public String getSummary() {
                try {
                    byte[] v = value();
                    int limit = (v[0] & 0xff) | (v[1] << 8);
                    return String.format("%dh %02dm %02ds", limit / 3600, limit / 60 % 60, limit % 60);
                } catch (NativeException e) {
                    return "";
                }
            }
        };
    }

    public static BackupTweak palNtscSelector() {
        return new BackupTweak(Backup.PAL_NTSC_SELECTOR, true, new byte[] {0}, new byte[] {1});
    }

    // Per-region default language tables (1 = enabled, 2 = disabled).
    private static final byte[] LANGS_ALL = langs("11111111111111111111111111111111111");
    private static final byte[] LANGS_AP2 = langs("12121211111221122222122112222222222");
    private static final byte[] LANGS_AU2 = langs("12121211111221122222122112222121222");
    private static final byte[] LANGS_CA2 = langs("12121122122222222222222222222222222");
    private static final byte[] LANGS_CE = langs("12111112222112211111112221212222222");
    private static final byte[] LANGS_CE3 = langs("12111112222122211111111221111222222");
    private static final byte[] LANGS_CEC = langs("12111112222112211111112221212212222");
    private static final byte[] LANGS_CN2 = langs("12121211111221122222222122222221222");
    private static final byte[] LANGS_J1 = langs("21222222222222222222222222222222222");
    private static final byte[] LANGS_RU3 = langs("12111112222112211111111221112212222");
    private static final byte[] LANGS_U2 = langs("12121122222222222222222222222222222");
    private static final byte[] LANGS_UC2 = langs("12121121122222222222222222222222222");

    private static final Map<String, byte[]> LANGS_BY_REGION = new HashMap<String, byte[]>();
    static {
        String[] regions = {"AP2", "AU2", "CA2", "CE", "CE3", "CE7", "CEC", "CEH", "CN1", "CN2", "E32", "E33", "E37",
                "E38", "EA8", "HK1", "IN5", "J1", "JE3", "KR2", "RU2", "RU3", "TW6", "U2", "UC2"};
        byte[][] tables = {LANGS_AP2, LANGS_AU2, LANGS_CA2, LANGS_CE, LANGS_CE3, LANGS_AU2, LANGS_CEC, LANGS_CE3,
                LANGS_AU2, LANGS_CN2, LANGS_AU2, LANGS_AU2, LANGS_AU2, LANGS_CN2, LANGS_AU2, LANGS_AU2, LANGS_AP2,
                LANGS_J1, LANGS_AP2, LANGS_AU2, LANGS_CE, LANGS_RU3, LANGS_AU2, LANGS_U2, LANGS_UC2};
        for (int i = 0; i < regions.length; i++)
            LANGS_BY_REGION.put(regions[i], tables[i]);
    }

    private static byte[] langs(String s) {
        byte[] b = new byte[s.length()];
        for (int i = 0; i < b.length; i++)
            b[i] = (byte) (s.charAt(i) - '0');
        return b;
    }

    /** "On" enables all languages; "off" restores the region's default set. */
    public static BackupTweak language() {
        return new BackupTweak(Backup.LANGUAGE, false, null, LANGS_ALL) {
            @Override
            protected byte[] getOffValue() throws NativeException {
                String region = Backup.getRegion();
                int i = region.indexOf('_');
                if (i < 0)
                    throw new NativeException("No underscore in region: " + region);
                byte[] langs = LANGS_BY_REGION.get(region.substring(i + 1));
                if (langs == null)
                    throw new NativeException("Unknown backup region: " + region);
                return langs;
            }

            @Override
            public boolean isAvailable() {
                if (!super.isAvailable())
                    return false;
                try {
                    for (byte b : value()) {
                        if (b != 1 && b != 2)
                            return false;
                    }
                    return true;
                } catch (NativeException e) {
                    return false;
                }
            }

            @Override
            public String getSummary() {
                try {
                    int count = 0;
                    byte[] v = value();
                    for (byte b : v) {
                        if (b == 1)
                            count++;
                    }
                    return count + " / " + v.length + " languages activated";
                } catch (NativeException e) {
                    return "";
                }
            }
        };
    }

    /** "Enabled" means protection is off, so protected settings can be written. */
    public static ItemActivity.SwitchItem.Adapter protection() {
        return new ItemActivity.SwitchItem.Adapter() {
            /** Refreshed by isAvailable() (the test costs several round trips). */
            private boolean unprotected;

            private boolean check() throws NativeException {
                unprotected = !Backup.isProtected();
                return unprotected;
            }

            @Override
            public boolean isAvailable() {
                try {
                    check();
                    return true;
                } catch (NativeException e) {
                    return false;
                }
            }

            @Override
            public boolean isEnabled() {
                return unprotected;
            }

            @Override
            public void setEnabled(boolean enabled) throws NativeException {
                Logger.info("Protection.setEnabled", "setting protection unlock to " + enabled);
                // Inside the chroot /setting is /android/setting. The backup service needs
                // Backup.bin there to set the flag, so create it via a sync and remove it after.
                File dir = new File("/setting");
                cleanup(dir);
                dir.mkdir();
                Native.backupSyncAll();
                Native.backupSetId1(enabled ? 0 : 1);
                cleanup(dir);
                if (check() != enabled)
                    throw new NativeException("Failed to set backup protection");
            }

            private void cleanup(File dir) throws NativeException {
                new File(dir, "Backup.bin").delete();
                new File(dir, "Backup.bak").delete();
                dir.delete();
                if (dir.exists())
                    throw new NativeException("Cannot delete backup data directory");
            }

            @Override
            public String getSummary() {
                return isEnabled() ? "Protection disabled" : "Protection enabled";
            }
        };
    }
}
