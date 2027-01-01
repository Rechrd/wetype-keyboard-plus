package dev.rechrd.wetypekeyboardplus;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.app.AlertDialog;
import android.app.Activity;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

final class SettingsView {
    private static volatile XposedService service;
    private static WeakReference<SettingsView> active = new WeakReference<>(null);
    private static boolean listening;

    private final android.content.Context activity;
    private final Activity dialogHost;
    private final LinearLayout root;
    private SharedPreferences prefs;

    SettingsView(MainActivity activity, LinearLayout root) {
        this.activity = activity;
        this.dialogHost = activity;
        this.root = root;
        active = new WeakReference<>(this);
        if (!listening) {
            listening = true;
            XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(XposedService bound) {
                    service = bound;
                    refreshActive();
                }

                @Override
                public void onServiceDied(XposedService disconnected) {
                    if (service == disconnected) {
                        service = null;
                        refreshActive();
                    }
                }
            });
        }
        refresh();
    }

    SettingsView(Activity host, android.content.Context context, LinearLayout root, SharedPreferences preferences) {
        this.activity = context;
        this.dialogHost = host;
        this.root = root;
        this.prefs = preferences;
        render();
    }

    private static void refreshActive() {
        SettingsView view = active.get();
        if (view != null) {
            view.root.post(view::refresh);
        }
    }

    private void refresh() {
        XposedService bound = service;
        try {
            prefs = bound == null ? null : bound.getRemotePreferences(ModuleSettings.GROUP);
        } catch (RuntimeException e) {
            prefs = null;
        }
        render();
    }

    private void render() {
        ModuleSettings values = ModuleSettings.read(prefs);
        root.removeAllViews();
        if (prefs == null) {
            TextView status = text("等待 LSPosed 连接，连接后即可修改设置。", 13, true);
            status.setPadding(dp(4), 0, dp(4), dp(10));
            root.addView(status);
        }

        LinearLayout toolbar = section("工具栏");
        choice(toolbar, "展开方式", values.expandedToolbar() ? "常态展开" : "空闲时收为圆钮", () ->
                choose("工具栏行为", new String[]{"常态展开", "空闲时收为圆钮"},
                        values.expandedToolbar() ? 0 : 1, index ->
                                save(edit -> edit.putBoolean(ModuleSettings.EXPANDED, index == 0))));
        divider(toolbar);
        toggle(toolbar, "V 模式", "按 V 展开操作胶囊并显示数字快捷键", values.vMode(), enabled ->
                save(edit -> edit.putBoolean(ModuleSettings.V_MODE, enabled)));

        LinearLayout appearance = section("外观");
        toggle(appearance, "平滑圆角", null, values.smoothCorners(), enabled ->
                save(edit -> edit.putBoolean(ModuleSettings.SMOOTH, enabled)));
        divider(appearance);
        choice(appearance, "键位偏好", values.macKeys() ? "macOS 图标" : "Windows 键名", () ->
                choose("键位偏好", new String[]{"macOS 图标", "Windows 键名"},
                        values.macKeys() ? 0 : 1, index ->
                                save(edit -> edit.putBoolean(ModuleSettings.MAC, index == 0))));

        LinearLayout speech = section("语音输入快捷键");
        voiceRow(speech, values, true);
        divider(speech);
        voiceRow(speech, values, false);
    }

    private void voiceRow(LinearLayout card, ModuleSettings values, boolean tap) {
        VoiceShortcut shortcut = tap ? values.tapShortcut() : values.holdShortcut();
        VoiceShortcut other = tap ? values.activeHold() : values.activeTap();
        boolean enabled = tap ? values.tapEnabled() : values.holdEnabled();
        String setting = tap ? ModuleSettings.TAP_SHORTCUT : ModuleSettings.HOLD_SHORTCUT;
        String enableSetting = tap ? ModuleSettings.TAP_ENABLED : ModuleSettings.HOLD_ENABLED;
        String title = tap ? "启动语音输入" : "按住说话";
        VoiceShortcut defaultKey = tap ? VoiceShortcut.TAP_DEFAULT : VoiceShortcut.HOLD_DEFAULT;
        Runnable clearKey = shortcut == null ? null : () -> save(edit ->
                edit.putString(setting, "").putBoolean(enableSetting, false));
        MaterialButton keycap = new MaterialButton(activity, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        keycap.setAllCaps(false);
        String keyLabel = shortcut == null ? "录入" : shortcut.label(values.macKeys());
        keycap.setText(keyLabel);
        keycap.setContentDescription("编辑" + title + "快捷键，"
                + (shortcut == null ? "未设置" : keyLabel));
        keycap.setSingleLine(true);
        keycap.setEllipsize(TextUtils.TruncateAt.END);
        keycap.setMinimumWidth(dp(52));
        keycap.setMinWidth(dp(52));
        keycap.setMaxWidth(dp(104));
        keycap.setMinimumHeight(dp(48));
        keycap.setMinHeight(dp(48));
        keycap.setPaddingRelative(dp(9), 0, dp(9), 0);
        keycap.setInsetTop(dp(9));
        keycap.setInsetBottom(dp(9));
        keycap.setCornerRadius(dp(8));
        keycap.setStrokeWidth(0);
        keycap.setBackgroundTintList(ColorStateList.valueOf(MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorSurfaceContainerHighest)));
        keycap.setTextColor(MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface));
        keycap.setEnabled(prefs != null);
        keycap.setOnClickListener(view -> capture(title, defaultKey, enabled ? other : null, clearKey,
                key -> save(edit -> edit.putString(setting, key.encode()))));

        String summary = tap ? "按任意键或点胶囊结束" : "松开按键结束";
        toggle(card, title, summary, enabled, keycap, checked -> {
            if (checked && shortcut == null) {
                render();
                capture(title, defaultKey, other, null, key -> save(edit -> edit.putString(setting, key.encode())
                        .putBoolean(enableSetting, true)));
            } else if (checked && shortcut.conflictsWith(other)) {
                Toast.makeText(activity, "与另一项已启用的语音快捷键冲突", Toast.LENGTH_SHORT).show();
                render();
            } else {
                save(edit -> edit.putBoolean(enableSetting, checked));
            }
        });
    }

    private void capture(String title, VoiceShortcut defaultKey, VoiceShortcut other,
            Runnable clearKey, Consumer<VoiceShortcut> saveKey) {
        SpannableString hint = new SpannableString(activity.getText(R.string.voice_shortcut_key_hint));
        hint.setSpan(new ForegroundColorSpan(activity.getColor(R.color.voice_shortcut_hint)),
                0, hint.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        List<Integer> pressed = new ArrayList<>();
        Set<Integer> held = new HashSet<>();
        VoiceShortcut[] selection = new VoiceShortcut[1];
        boolean[] releasing = new boolean[1];
        AlertDialog.Builder builder = new AlertDialog.Builder(dialogHost)
                .setTitle(title)
                .setMessage(hint)
                .setNegativeButton("取消", null)
                .setNeutralButton("默认键位", (view, which) -> saveKey.accept(defaultKey))
                .setPositiveButton("保存", (view, which) -> saveKey.accept(selection[0]));
        MaterialButton clear = null;
        if (clearKey != null) {
            LinearLayout actions = new LinearLayout(activity);
            actions.setPaddingRelative(dp(16), 0, dp(16), 0);
            clear = new MaterialButton(activity, null, android.R.attr.borderlessButtonStyle);
            clear.setText("清除快捷键");
            clear.setTextColor(activity.getColor(R.color.voice_shortcut_hint));
            actions.addView(clear);
            builder.setView(actions);
        }
        AlertDialog dialog = builder.create();
        if (clear != null) {
            clear.setOnClickListener(view -> {
                dialog.dismiss();
                clearKey.run();
            });
        }
        Window window = dialog.getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        dialog.setOnKeyListener((view, key, event) -> {
            if (key == KeyEvent.KEYCODE_BACK) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (held.isEmpty()) {
                    pressed.clear();
                    releasing[0] = false;
                    selection[0] = null;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                }
                if (held.add(key) && !releasing[0]) {
                    pressed.add(key);
                    VoiceShortcut captured = new VoiceShortcut(pressed);
                    dialog.setMessage(TextUtils.concat(
                            captured.label(ModuleSettings.read(prefs).macKeys()), "\n\n", hint));
                }
            } else if (event.getAction() == KeyEvent.ACTION_UP && held.remove(key)) {
                releasing[0] = true;
                if (!held.isEmpty()) {
                    return true;
                }
                VoiceShortcut captured = new VoiceShortcut(pressed);
                if (!captured.valid()) {
                    dialog.setMessage(hint);
                } else if (captured.conflictsWith(other)) {
                    dialog.setMessage("此键位与另一项已启用的语音快捷键冲突。");
                } else {
                    selection[0] = captured;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                }
            }
            return true;
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!defaultKey.conflictsWith(other));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
    }

    private void choose(String title, String[] options, int checked, Consumer<Integer> onChoice) {
        new AlertDialog.Builder(dialogHost).setTitle(title)
                .setSingleChoiceItems(options, checked, (dialog, index) -> {
                    dialog.dismiss();
                    onChoice.accept(index);
                })
                .setNegativeButton("取消", null).show();
    }

    private void save(Consumer<SharedPreferences.Editor> change) {
        try {
            if (prefs == null) {
                return;
            }
            SharedPreferences.Editor edit = prefs.edit();
            change.accept(edit);
            if (!edit.commit()) {
                Toast.makeText(activity, "设置未能保存", Toast.LENGTH_SHORT).show();
            }
            render();
        } catch (RuntimeException e) {
            Toast.makeText(activity, "LSPosed 连接已断开", Toast.LENGTH_SHORT).show();
            refresh();
        }
    }

    private LinearLayout section(String title) {
        TextView heading = new TextView(activity, null, 0, R.style.HomeSectionHeading);
        heading.setText(title);
        ViewCompat.setAccessibilityHeading(heading, true);
        root.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        MaterialCardView surface = new MaterialCardView(activity);
        surface.setCardBackgroundColor(MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorSurfaceContainerLow));
        surface.setRadius(dp(14));
        surface.setCardElevation(0);
        surface.setStrokeWidth(0);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        surface.addView(panel);
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, -2);
        bounds.bottomMargin = dp(16);
        root.addView(surface, bounds);
        return panel;
    }

    private void divider(LinearLayout section) {
        View line = new View(activity);
        line.setBackgroundColor(ColorUtils.setAlphaComponent(MaterialColors.getColor(root,
                com.google.android.material.R.attr.colorOnSurface), 20));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, dp(1));
        bounds.setMarginStart(dp(14));
        bounds.setMarginEnd(dp(14));
        section.addView(line, bounds);
    }

    private LinearLayout row(LinearLayout section) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPaddingRelative(dp(14), dp(8), dp(14), dp(8));
        section.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void toggle(LinearLayout section, String label, String summary, boolean checked,
            Consumer<Boolean> setter) {
        toggle(section, label, summary, checked, null, setter);
    }

    private void toggle(LinearLayout section, String label, String summary, boolean checked,
            View accessory, Consumer<Boolean> setter) {
        LinearLayout row = row(section);
        LinearLayout labels = new LinearLayout(activity);
        labels.setOrientation(LinearLayout.VERTICAL);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        labels.addView(text(label, 16, false));
        if (summary != null) {
            TextView description = text(summary, 13, true);
            description.setPadding(0, dp(3), 0, 0);
            labels.addView(description);
        }
        // The switch supplies the accessible name and state for the full row.
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (accessory != null) {
            LinearLayout.LayoutParams accessoryBounds = new LinearLayout.LayoutParams(-2, -2);
            accessoryBounds.setMarginStart(dp(8));
            row.addView(accessory, accessoryBounds);
        }
        MaterialSwitch toggle = new MaterialSwitch(activity);
        toggle.setContentDescription(summary == null ? label : label + "，" + summary);
        toggle.setMinHeight(dp(48));
        toggle.setChecked(checked);
        toggle.setEnabled(prefs != null);
        toggle.setOnCheckedChangeListener((view, value) -> setter.accept(value));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-2, -2);
        bounds.setMarginStart(dp(12));
        row.addView(toggle, bounds);
        if (prefs != null) {
            labels.setOnClickListener(view -> toggle.performClick());
        }
    }

    private void choice(LinearLayout section, String label, String selected, Runnable onClick) {
        LinearLayout row = row(section);
        row.addView(text(label, 16, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView value = text(selected, 14, true);
        value.setGravity(Gravity.END);
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(0, -2, 1);
        bounds.setMarginStart(dp(8));
        row.addView(value, bounds);
        android.widget.ImageView arrow = new android.widget.ImageView(activity);
        arrow.setImageResource(R.drawable.ic_chevron_right);
        arrow.setImageTintList(android.content.res.ColorStateList.valueOf(value.getCurrentTextColor()));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
        if (prefs != null) {
            TypedValue ripple = new TypedValue();
            if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                row.setBackgroundResource(ripple.resourceId);
            }
            row.setFocusable(true);
            row.setOnClickListener(view -> onClick.run());
        }
    }

    private TextView text(String label, int sp, boolean secondary) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        int foreground = MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnSurface);
        view.setTextColor(secondary ? ColorUtils.setAlphaComponent(foreground, 184) : foreground);
        return view;
    }

    private int dp(int dp) {
        return Math.round(dp * root.getResources().getDisplayMetrics().density);
    }
}
