package io.github.a6000.tweak;

import android.os.Bundle;

public class BootActivity extends ItemActivity {
    /** A switch backed by a boot.conf flag. */
    private static class ConfigSwitch implements SwitchItem.Adapter {
        private final String key;
        private final boolean def;
        private final String summary;

        ConfigSwitch(String key, boolean def, String summary) {
            this.key = key;
            this.def = def;
            this.summary = summary;
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public boolean isEnabled() {
            return Config.get(key, def);
        }

        @Override
        public void setEnabled(boolean enabled) throws Exception {
            Config.set(key, enabled);
        }

        @Override
        public String getSummary() {
            return summary;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addLabel("At every power-on (and when the app menu opens), without opening this app:");
        addSwitch("Enable Wifi", new ConfigSwitch(Config.WIFI, false, "Needed for telnet and ADB"));
        addSwitch("Start telnet", new ConfigSwitch(Config.TELNET, false, "Root shell on port 23, no password"));
        addSwitch("Start ADB", new ConfigSwitch(Config.ADB, false, "adbd on port 5555"));

        addLabel("Memory patches, applied at power-on (RAM only, never written to flash):");
        for (final Patches.Patch patch : Patches.load(this)) {
            addSwitch(patch.title, new ConfigSwitch(Config.patchKey(patch.name), patch.defaultOn, "") {
                @Override
                public void setEnabled(boolean enabled) throws Exception {
                    super.setEnabled(enabled);
                    // Apply or revert right away; the result shows up in the status file.
                    Patches.runBootScript(BootActivity.this, "manual");
                    Thread.sleep(1500);
                }

                @Override
                public String getSummary() {
                    String status = patch.getStatus();
                    if (status == null) return "Not applied yet";
                    switch (status) {
                        case "patched": return "Active";
                        case "stock": return "Inactive";
                        case "mismatch": return "Unexpected code: not this firmware version?";
                        case "nolib": return "Target library not loaded";
                        default: return status;
                    }
                }
            });
        }

        addButton("Run power-on actions now", () -> {
            try {
                Patches.runBootScript(this, "manual");
                Config.log("manual", "patches: started");
            } catch (NativeException e) {
                Config.log("manual", "patches: FAILED: " + e);
            }
        });
    }
}
