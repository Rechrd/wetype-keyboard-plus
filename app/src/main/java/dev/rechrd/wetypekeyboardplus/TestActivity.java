package dev.rechrd.wetypekeyboardplus;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.textfield.TextInputEditText;

public final class TestActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SystemBarStyle.prepare(this);
        setContentView(R.layout.activity_test);
        applyInsets();

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.test_title);
        toolbar.setNavigationOnClickListener(view -> finish());

        TextInputEditText input = findViewById(R.id.input);
        findViewById(R.id.clear).setOnClickListener(view -> {
            input.setText("");
            input.requestFocus();
        });
    }

    private void applyInsets() {
        View root = findViewById(R.id.root);
        View toolbar = findViewById(R.id.toolbar);
        View content = findViewById(R.id.content);
        final int left = content.getPaddingLeft();
        final int top = content.getPaddingTop();
        final int right = content.getPaddingRight();
        final int bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            toolbar.setPadding(0, bars.top, 0, 0);
            content.setPadding(left + bars.left, top, right + bars.right,
                    bottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }
}
