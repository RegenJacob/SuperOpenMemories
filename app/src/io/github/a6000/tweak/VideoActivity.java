package io.github.a6000.tweak;

import android.os.Bundle;

public class VideoActivity extends ItemActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addSwitch("Disable video recording limit", Tweaks.recLimit());
        addSwitch("Disable 4K video recording limit (RX100M4 only)", Tweaks.recLimit4k());
    }
}
