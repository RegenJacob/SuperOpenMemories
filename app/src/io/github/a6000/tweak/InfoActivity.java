package io.github.a6000.tweak;

import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

public class InfoActivity extends ItemActivity {
    /** Reads a value once per update; logs it and shows "(not available)" on errors. */
    public abstract static class Info implements InfoItem.Adapter {
        private final String key;
        private String value;

        protected Info(String key) {
            this.key = key;
        }

        protected abstract String read() throws Exception;

        @Override
        public boolean isAvailable() {
            try {
                value = read();
                Logger.info("InfoAdapter", String.format("%s: %s", key, value));
                return true;
            } catch (Exception e) {
                Logger.error("InfoAdapter", key, e);
                return false;
            }
        }

        @Override
        public String getValue() {
            return value;
        }
    }

    private static Info backupString(String key, final Backup.Property property) {
        return new Info(key) {
            @Override
            protected String read() throws NativeException {
                return property.readString();
            }
        };
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addInfo("Model", backupString("Model", Backup.MODEL_NAME));

        addInfo("Serial number", new Info("Serial number") {
            @Override
            protected String read() throws NativeException {
                return Backup.SERIAL_NUMBER.readHex();
            }
        });

        addInfo("Backup region", new Info("Backup region") {
            @Override
            protected String read() throws NativeException {
                return Backup.getRegion();
            }
        });

        addInfo("App version", new Info("App version") {
            @Override
            protected String read() throws PackageManager.NameNotFoundException {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            }
        });

        addInfo("Android version", new Info("Android version") {
            @Override
            protected String read() {
                return Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")";
            }
        });

        addInfo("Java API version", backupString("Java API version", Backup.ANDROID_PLATFORM_VERSION));
    }
}
