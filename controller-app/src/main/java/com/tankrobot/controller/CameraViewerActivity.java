package com.tankrobot.controller;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.TextView;
import android.widget.LinearLayout;

/** Camera relay viewer; requires the Brain camera preview activity to be running. */
public class CameraViewerActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String ip = getIntent().getStringExtra("brainIp");
        if (ip == null || ip.trim().isEmpty()) ip = "10.10.10.10";
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(0xFF10151D);
        root.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("TANK CAMERAS — " + ip + ":8766");
        title.setTextSize(16); title.setTextColor(0xFFE7EDF4); title.setPadding(12, 10, 12, 10);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        WebView web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setDomStorageEnabled(false);
        settings.setLoadsImagesAutomatically(true);
        web.setWebChromeClient(new WebChromeClient());
        web.loadUrl("http://" + ip + ":8766/");
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }
}
