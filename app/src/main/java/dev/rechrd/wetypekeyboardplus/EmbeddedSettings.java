package dev.rechrd.wetypekeyboardplus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.view.ContextThemeWrapper;
import android.widget.LinearLayout;
import android.widget.ScrollView;

final class EmbeddedSettings {
    static boolean isEmbedded(Context host, ApplicationInfo module) {
        return module.sourceDir != null && module.sourceDir.startsWith(host.getApplicationInfo().dataDir + "/");
    }

    // The homepage process is the sole writer. The IME asks Android to reload the
    // preferences on each new input session so both processes see changes when typing resumes.
    @SuppressWarnings("deprecation")
    static SharedPreferences preferences(Context host) {
        return host.getSharedPreferences("wetype_keyboard_plus_settings", Context.MODE_MULTI_PROCESS);
    }

    static void open(Activity host, ApplicationInfo module) throws Exception {
        Resources resources = host.getPackageManager().getResourcesForApplication(module);
        ContextThemeWrapper context = new ContextThemeWrapper(host, R.style.AppTheme) {
            @Override public Resources getResources() { return resources; }
            @Override public AssetManager getAssets() { return resources.getAssets(); }
            @Override public ClassLoader getClassLoader() { return EmbeddedSettings.class.getClassLoader(); }
            @Override protected void onApplyThemeResource(Resources.Theme theme, int id, boolean first) {
                theme.applyStyle(id, true);
            }
        };
        // A fresh theme must belong to the module's resource table.
        Resources.Theme theme = resources.newTheme();
        theme.applyStyle(R.style.AppTheme, true);
        context.setTheme(theme);
        ScrollView scroll = new ScrollView(context);
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * resources.getDisplayMetrics().density);
        form.setPadding(pad, pad, pad, pad);
        scroll.addView(form);
        new SettingsView(host, context, form, preferences(host));
        new AlertDialog.Builder(host).setTitle("实体键盘增强设置").setView(scroll)
                .setPositiveButton("完成", null).show();
    }
}
