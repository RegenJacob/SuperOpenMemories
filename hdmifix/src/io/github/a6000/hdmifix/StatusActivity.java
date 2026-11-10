package io.github.a6000.hdmifix;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;

/** Applies the patch on open and shows the log. MENU returns to the camera. */
public class StatusActivity extends Activity {
    private TextView text;
    private final Handler handler = new Handler();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        text = new TextView(this);
        text.setTextSize(14);
        setContentView(text);
        try {
            Patcher.run(this, "manual");
            text.setText("Applying...");
        } catch (Exception e) {
            text.setText("Shell.exec failed: " + e);
        }
        handler.postDelayed(new Runnable() {
            public void run() { showLog(); }
        }, 2500);
    }

    private void showLog() {
        StringBuilder sb = new StringBuilder("HDMI Fix (MENU to exit)\n\n");
        try {
            BufferedReader r = new BufferedReader(new FileReader(Patcher.logFile()));
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            r.close();
        } catch (Exception e) {
            sb.append("no log yet: ").append(e);
        }
        text.setText(sb);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            finish();
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
