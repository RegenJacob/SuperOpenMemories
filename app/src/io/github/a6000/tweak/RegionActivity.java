package io.github.a6000.tweak;

import android.os.Bundle;

public class RegionActivity extends ItemActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addSwitch("Unlock all languages", Tweaks.language());
        addSwitch("Enable PAL / NTSC selector & warning", Tweaks.palNtscSelector());
    }
}
