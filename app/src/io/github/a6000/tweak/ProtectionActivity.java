package io.github.a6000.tweak;

import android.os.Bundle;

public class ProtectionActivity extends ItemActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Upstream Tweak falls back to a root helper (libprotectiontweak) for Japanese-only (J1)
        // cameras; that path isn't ported.
        addSwitch("Unlock protected settings", Tweaks.protection());
    }
}
