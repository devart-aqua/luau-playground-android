package org.devartaqua.luauplayground;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String SOURCE_KEY = "source";
    private static final String DEFAULT_SOURCE =
            "local part = Instance.new(\"Part\")\n"
                    + "part.Name = \"OfflinePart\"\n"
                    + "part.Position = Vector3.new(0, 2, 0)\n"
                    + "part.Parent = workspace\n"
                    + "print(\"Hello from Luau, offline!\")\n"
                    + "print(\"Position Y:\", part.Position.Y)\n";

    private final ExecutorService runner = Executors.newSingleThreadExecutor();
    private EditText sourceEditor;
    private TextView outputView;
    private CubeSurfaceView cubeView;
    private Button runButton;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(17, 24, 32));
        getWindow().setNavigationBarColor(Color.rgb(17, 24, 32));
        buildInterface();
    }

    private void buildInterface() {
        int padding = dp(12);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padding, padding, padding, padding);
        root.setBackgroundColor(Color.rgb(17, 24, 32));
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                view.setPadding(padding,
                        padding + insets.getSystemWindowInsetTop(),
                        padding,
                        padding + insets.getSystemWindowInsetBottom());
                return insets;
            });
        }

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        logo.setContentDescription("Luau Playground logo");
        LinearLayout.LayoutParams logoLayout = new LinearLayout.LayoutParams(dp(36), dp(36));
        logoLayout.setMargins(0, 0, dp(10), 0);
        header.addView(logo, logoLayout);

        TextView title = new TextView(this);
        title.setText("LUAU PLAYGROUND");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));

        runButton = new Button(this);
        runButton.setText("Run");
        runButton.setTextColor(Color.rgb(17, 24, 32));
        runButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(83, 216, 163)));
        runButton.setOnClickListener(this::runScript);
        header.addView(runButton, new LinearLayout.LayoutParams(dp(88), dp(44)));
        root.addView(header);

        TextView editorLabel = sectionLabel("SCRIPT");
        root.addView(editorLabel);

        sourceEditor = new EditText(this);
        sourceEditor.setGravity(Gravity.TOP | Gravity.START);
        sourceEditor.setTextSize(14);
        sourceEditor.setTypeface(Typeface.MONOSPACE);
        sourceEditor.setTextColor(Color.rgb(224, 231, 238));
        sourceEditor.setHintTextColor(Color.rgb(130, 145, 158));
        sourceEditor.setHint("Write Luau here");
        sourceEditor.setBackgroundColor(Color.rgb(25, 35, 45));
        sourceEditor.setPadding(dp(10), dp(8), dp(10), dp(8));
        sourceEditor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        sourceEditor.setHorizontallyScrolling(true);
        sourceEditor.setSingleLine(false);
        sourceEditor.setText(getPreferences(MODE_PRIVATE)
                .getString(SOURCE_KEY, DEFAULT_SOURCE));
        root.addView(sourceEditor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 3));

        TextView outputLabel = sectionLabel("OUTPUT");
        root.addView(outputLabel);
        ScrollView outputScroll = new ScrollView(this);
        outputScroll.setBackgroundColor(Color.rgb(25, 35, 45));
        outputView = new TextView(this);
        outputView.setText("Ready. Scripts run locally in a restricted Luau VM.");
        outputView.setTextColor(Color.rgb(173, 190, 204));
        outputView.setTextSize(13);
        outputView.setTypeface(Typeface.MONOSPACE);
        outputView.setPadding(dp(10), dp(8), dp(10), dp(8));
        outputScroll.addView(outputView);
        root.addView(outputScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        root.addView(sectionLabel("3D PREVIEW - SIMULATED PARTS"));
        cubeView = new CubeSurfaceView(this);
        root.addView(cubeView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 2));

        setContentView(root);
    }

    private TextView sectionLabel(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(Color.rgb(83, 216, 163));
        view.setTextSize(11);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, dp(10), 0, dp(5));
        return view;
    }

    private void runScript(View ignored) {
        final String source = sourceEditor.getText().toString();
        getPreferences(MODE_PRIVATE).edit().putString(SOURCE_KEY, source).apply();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(sourceEditor.getWindowToken(), 0);
        runButton.setEnabled(false);
        outputView.setText("Running locally...");

        runner.execute(() -> {
            int[] partCount = new int[]{0};
            final String output;
            try {
                output = LuauRunner.runScript(source, partCount);
            } catch (UnsatisfiedLinkError error) {
                runOnUiThread(() -> {
                    runButton.setEnabled(true);
                    outputView.setText("Native Luau runtime is unavailable: " + error.getMessage());
                });
                return;
            }
            final int displayedParts = partCount[0];
            runOnUiThread(() -> {
                runButton.setEnabled(true);
                outputView.setText(output.isEmpty() ? "(no output)" : output);
                cubeView.setPartCount(displayedParts);
            });
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sourceEditor != null)
            getPreferences(MODE_PRIVATE).edit()
                    .putString(SOURCE_KEY, sourceEditor.getText().toString())
                    .apply();
        if (cubeView != null)
            cubeView.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cubeView != null)
            cubeView.onResume();
    }

    @Override
    protected void onDestroy() {
        runner.shutdownNow();
        super.onDestroy();
    }
}
