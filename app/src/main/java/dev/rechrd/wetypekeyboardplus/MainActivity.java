package dev.rechrd.wetypekeyboardplus;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class MainActivity extends AppCompatActivity {
    private static final int MAX_CONTENT_WIDTH_DP = 520;

    private SettingsView settingsView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SystemBarStyle.prepare(this);
        setContentView(R.layout.activity_main);
        applyContentWidth();
        applyInsets();
        ViewCompat.setAccessibilityHeading(findViewById(R.id.support_heading), true);
        settingsView = new SettingsView(this, findViewById(R.id.settings));

        TextView heroMeta = findViewById(R.id.hero_meta);
        heroMeta.setText(getString(R.string.hero_meta, versionName()));

        findViewById(R.id.test_row).setOnClickListener(view ->
                startActivity(new Intent(this, TestActivity.class)));
        findViewById(R.id.instructions_row).setOnClickListener(view ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.instructions_title)
                        .setMessage(R.string.instructions)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
        findViewById(R.id.qq_row).setOnClickListener(view ->
                openUrl(getString(R.string.qq_group_url)));
        findViewById(R.id.repository_row).setOnClickListener(view ->
                openUrl(getString(R.string.repository_url)));
        findViewById(R.id.license_row).setOnClickListener(view ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.license_dialog_title)
                        .setMessage(R.string.license_dialog_message)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
    }

    private void applyContentWidth() {
        View content = findViewById(R.id.content);
        int widthDp = getResources().getConfiguration().screenWidthDp;
        int extraDp = Math.max(0, (widthDp - MAX_CONTENT_WIDTH_DP) / 2);
        int extraPx = Math.round(extraDp * getResources().getDisplayMetrics().density);
        content.setPadding(
                content.getPaddingLeft() + extraPx,
                content.getPaddingTop(),
                content.getPaddingRight() + extraPx,
                content.getPaddingBottom());
    }

    private void applyInsets() {
        View root = findViewById(R.id.root);
        View scroll = root;
        final int left = scroll.getPaddingLeft();
        final int top = scroll.getPaddingTop();
        final int right = scroll.getPaddingRight();
        final int bottom = scroll.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            scroll.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }
}
