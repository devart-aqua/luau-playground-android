package org.devartaqua.luauplayground;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_IMPORT = 100;
    private static final int REQUEST_EXPORT = 101;
    private static final int MAX_IMPORT_BYTES = 256 * 1024;
    private static final String DEFAULT_SOURCE =
            "local left = Instance.new(\"Part\")\n"
                    + "left.Name = \"Green block\"\n"
                    + "left.Position = Vector3.new(-2, 0, 0)\n"
                    + "left.Size = Vector3.new(2, 2, 2)\n"
                    + "left.Color = Color3.fromRGB(65, 210, 155)\n"
                    + "left.Parent = workspace\n"
                    + "\n"
                    + "local right = Instance.new(\"Part\")\n"
                    + "right.Name = \"Blue block\"\n"
                    + "right.Position = Vector3.new(2, 0, 0)\n"
                    + "right.Size = Vector3.new(1, 3, 1)\n"
                    + "right.Color = Color3.fromRGB(90, 155, 245)\n"
                    + "right.Parent = workspace\n"
                    + "\n"
                    + "print(\"Parts in preview:\", #workspace:GetChildren())\n";
    private static final String[] EXAMPLE_NAMES = {
            "Colored blocks", "Vector3 math", "Nested parts"
    };
    private static final String[] EXAMPLE_SCRIPTS = {
            DEFAULT_SOURCE,
            "local origin = Vector3.new(1, 2, 3)\n"
                    + "local direction = Vector3.xAxis * 4 + Vector3.yAxis\n"
                    + "local point = origin + direction\n"
                    + "print(\"Point:\", point)\n"
                    + "print(\"Distance from origin:\", point.Magnitude)\n",
            "local folder = Instance.new(\"Folder\")\n"
                    + "folder.Name = \"Model\"\n"
                    + "folder.Parent = workspace\n"
                    + "for i = 1, 3 do\n"
                    + "    local part = Instance.new(\"Part\")\n"
                    + "    part.Position = Vector3.new(i * 2 - 4, 0, 0)\n"
                    + "    part.Color = Color3.fromRGB(i * 70, 180, 240)\n"
                    + "    part.Parent = folder\n"
                    + "end\n"
                    + "print(\"Descendants:\", #workspace:GetDescendants())\n"
    };

    private final ExecutorService runner = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable savePendingScript = this::saveCurrentScript;
    private ProjectStore projects;
    private LineNumberEditText sourceEditor;
    private TextView lineNumbers;
    private TextView projectTitle;
    private TextView outputView;
    private CubeSurfaceView cubeView;
    private Button runButton;
    private boolean loadingProject;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(17, 24, 32));
        getWindow().setNavigationBarColor(Color.rgb(17, 24, 32));
        projects = new ProjectStore(this, DEFAULT_SOURCE);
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
        logoLayout.setMargins(0, 0, dp(7), 0);
        header.addView(logo, logoLayout);

        projectTitle = new TextView(this);
        projectTitle.setTextColor(Color.WHITE);
        projectTitle.setTextSize(14);
        projectTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        projectTitle.setSingleLine(true);
        projectTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        projectTitle.setOnClickListener(this::showProjectsMenu);
        header.addView(projectTitle, new LinearLayout.LayoutParams(0, dp(48), 1));

        runButton = actionButton("Run");
        runButton.setOnClickListener(this::runScript);
        header.addView(runButton, new LinearLayout.LayoutParams(dp(72), dp(42)));
        Button moreButton = actionButton("More");
        moreButton.setOnClickListener(this::showToolsMenu);
        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(dp(68), dp(42));
        moreParams.setMargins(dp(4), 0, 0, 0);
        header.addView(moreButton, moreParams);
        root.addView(header);

        LinearLayout editorLabelRow = new LinearLayout(this);
        editorLabelRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView editorLabel = sectionLabel("SCRIPT");
        editorLabelRow.addView(editorLabel, new LinearLayout.LayoutParams(0, dp(32), 1));
        Button examplesButton = smallButton("Examples");
        examplesButton.setOnClickListener(this::showExamplesMenu);
        editorLabelRow.addView(examplesButton);
        root.addView(editorLabelRow);

        LinearLayout editorRow = new LinearLayout(this);
        editorRow.setBackgroundColor(Color.rgb(25, 35, 45));
        lineNumbers = new TextView(this);
        lineNumbers.setTextColor(Color.rgb(105, 126, 139));
        lineNumbers.setTextSize(14);
        lineNumbers.setTypeface(Typeface.MONOSPACE);
        lineNumbers.setGravity(Gravity.TOP | Gravity.RIGHT);
        lineNumbers.setPadding(dp(7), dp(8), dp(6), dp(8));
        editorRow.addView(lineNumbers, new LinearLayout.LayoutParams(dp(40),
                LinearLayout.LayoutParams.MATCH_PARENT));

        sourceEditor = new LineNumberEditText(this);
        sourceEditor.setGravity(Gravity.TOP | Gravity.START);
        sourceEditor.setTextSize(14);
        sourceEditor.setTypeface(Typeface.MONOSPACE);
        sourceEditor.setTextColor(Color.rgb(224, 231, 238));
        sourceEditor.setHintTextColor(Color.rgb(130, 145, 158));
        sourceEditor.setHint("Write Luau here");
        sourceEditor.setBackgroundColor(Color.TRANSPARENT);
        sourceEditor.setPadding(dp(5), dp(8), dp(8), dp(8));
        sourceEditor.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        sourceEditor.setHorizontallyScrolling(true);
        sourceEditor.setSingleLine(false);
        sourceEditor.setText(projects.getActiveScript());
        sourceEditor.setOnScrollListener(() -> lineNumbers.scrollTo(0, sourceEditor.getScrollY()));
        sourceEditor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                updateLineNumbers();
                if (!loadingProject) {
                    handler.removeCallbacks(savePendingScript);
                    handler.postDelayed(savePendingScript, 300);
                }
            }

            @Override
            public void afterTextChanged(Editable editable) {
                SyntaxHighlighter.apply(sourceEditor);
            }
        });
        editorRow.addView(sourceEditor, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        root.addView(editorRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 3));
        updateLineNumbers();
        SyntaxHighlighter.apply(sourceEditor);

        LinearLayout outputLabelRow = new LinearLayout(this);
        outputLabelRow.setGravity(Gravity.CENTER_VERTICAL);
        outputLabelRow.addView(sectionLabel("OUTPUT"),
                new LinearLayout.LayoutParams(0, dp(32), 1));
        Button copyButton = smallButton("Copy");
        copyButton.setOnClickListener(view -> copyOutput());
        outputLabelRow.addView(copyButton);
        Button clearButton = smallButton("Clear");
        clearButton.setOnClickListener(view -> outputView.setText(""));
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
        clearParams.setMargins(dp(5), 0, 0, 0);
        outputLabelRow.addView(clearButton, clearParams);
        root.addView(outputLabelRow);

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

        root.addView(sectionLabel("3D PREVIEW - DRAG TO ROTATE, PINCH TO ZOOM"));
        cubeView = new CubeSurfaceView(this);
        root.addView(cubeView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 2));
        updateProjectTitle();
        setContentView(root);
    }

    private Button actionButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(Color.rgb(17, 24, 32));
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                Color.rgb(83, 216, 163)));
        return button;
    }

    private Button smallButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(11);
        button.setMinHeight(dp(30));
        button.setMinimumHeight(dp(30));
        button.setPadding(dp(8), 0, dp(8), 0);
        return button;
    }

    private TextView sectionLabel(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(Color.rgb(83, 216, 163));
        view.setTextSize(11);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, dp(8), 0, dp(4));
        return view;
    }

    private void updateLineNumbers() {
        if (sourceEditor == null || lineNumbers == null) {
            return;
        }
        int count = Math.max(1, sourceEditor.getLineCount());
        StringBuilder numbers = new StringBuilder(count * 3);
        for (int line = 1; line <= count; line++) {
            if (line > 1) {
                numbers.append('\n');
            }
            numbers.append(line);
        }
        lineNumbers.setText(numbers);
    }

    private void updateProjectTitle() {
        projectTitle.setText(projects.getActiveName() + "  ▾");
    }

    private void saveCurrentScript() {
        if (sourceEditor != null) {
            projects.saveActiveScript(sourceEditor.getText().toString());
        }
    }

    private void activateProject(String name) {
        saveCurrentScript();
        projects.activate(name);
        displayActiveProject();
    }

    private void displayActiveProject() {
        loadingProject = true;
        sourceEditor.setText(projects.getActiveScript());
        sourceEditor.setSelection(sourceEditor.length());
        loadingProject = false;
        updateLineNumbers();
        updateProjectTitle();
        cubeView.setParts(new float[0]);
        outputView.setText("Loaded " + projects.getActiveName() + ". Tap Run to preview it.");
    }

    private void showProjectsMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (String name : projects.names()) {
            menu.getMenu().add(name).setOnMenuItemClickListener(item -> {
                activateProject(name);
                return true;
            });
        }
        menu.getMenu().add("New script").setOnMenuItemClickListener(item -> {
            promptForName("New script", "Script " + (projects.names().size() + 1), name -> {
                saveCurrentScript();
                projects.create(name, "");
                displayActiveProject();
            });
            return true;
        });
        menu.getMenu().add("Rename current").setOnMenuItemClickListener(item -> {
            promptForName("Rename script", projects.getActiveName(), name -> {
                projects.renameActive(name);
                updateProjectTitle();
            });
            return true;
        });
        menu.getMenu().add("Import .luau file").setOnMenuItemClickListener(item -> {
            saveCurrentScript();
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/*");
            startActivityForResult(intent, REQUEST_IMPORT);
            return true;
        });
        menu.getMenu().add("Export .luau file").setOnMenuItemClickListener(item -> {
            saveCurrentScript();
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TITLE, projects.getActiveName() + ".luau");
            startActivityForResult(intent, REQUEST_EXPORT);
            return true;
        });
        menu.show();
    }

    private void showExamplesMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (int index = 0; index < EXAMPLE_NAMES.length; index++) {
            final int selected = index;
            menu.getMenu().add(EXAMPLE_NAMES[index]).setOnMenuItemClickListener(item -> {
                loadingProject = true;
                sourceEditor.setText(EXAMPLE_SCRIPTS[selected]);
                sourceEditor.setSelection(0);
                loadingProject = false;
                saveCurrentScript();
                return true;
            });
        }
        menu.show();
    }

    private void showToolsMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("Copy output").setOnMenuItemClickListener(item -> {
            copyOutput();
            return true;
        });
        menu.getMenu().add("Clear output").setOnMenuItemClickListener(item -> {
            outputView.setText("");
            return true;
        });
        menu.show();
    }

    private interface NameCallback {
        void onName(String name);
    }

    private void promptForName(String title, String initial, NameCallback callback) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(initial);
        input.setSelection(input.length());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> callback.onName(
                        input.getText().toString()))
                .show();
    }

    private void copyOutput() {
        String text = outputView.getText().toString();
        ClipboardManager clipboard = (ClipboardManager) getSystemService(
                Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Luau output", text));
            Toast.makeText(this, "Output copied", Toast.LENGTH_SHORT).show();
        }
    }

    private void runScript(View ignored) {
        saveCurrentScript();
        final String source = sourceEditor.getText().toString();
        InputMethodManager inputMethod = (InputMethodManager) getSystemService(
                Context.INPUT_METHOD_SERVICE);
        if (inputMethod != null) {
            inputMethod.hideSoftInputFromWindow(sourceEditor.getWindowToken(), 0);
        }
        runButton.setEnabled(false);
        outputView.setText("Running locally...");

        runner.execute(() -> {
            final LuauRunner.Result result;
            try {
                result = LuauRunner.runScript(source);
            } catch (UnsatisfiedLinkError | JSONException error) {
                runOnUiThread(() -> {
                    runButton.setEnabled(true);
                    outputView.setText("Could not run script: " + error.getMessage());
                });
                return;
            }
            runOnUiThread(() -> {
                runButton.setEnabled(true);
                outputView.setText(result.output.isEmpty() ? "(no output)" : result.output);
                cubeView.setParts(result.parts);
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        try {
            if (requestCode == REQUEST_IMPORT) {
                String contents = readImportedScript(data.getData());
                loadingProject = true;
                sourceEditor.setText(contents);
                sourceEditor.setSelection(0);
                loadingProject = false;
                saveCurrentScript();
                updateLineNumbers();
                Toast.makeText(this, "Script imported", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQUEST_EXPORT) {
                try (OutputStream output = getContentResolver().openOutputStream(data.getData())) {
                    if (output == null) {
                        throw new IOException("The selected destination could not be opened.");
                    }
                    output.write(sourceEditor.getText().toString().getBytes(StandardCharsets.UTF_8));
                    Toast.makeText(this, "Script exported", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (IOException error) {
            Toast.makeText(this, "File operation failed: " + error.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private String readImportedScript(android.net.Uri uri) throws IOException {
        InputStream selectedFile = getContentResolver().openInputStream(uri);
        if (selectedFile == null) {
            throw new IOException("The selected file could not be opened.");
        }
        try (InputStream input = selectedFile;
             BufferedReader reader = new BufferedReader(new InputStreamReader(input,
                     StandardCharsets.UTF_8))) {
            StringBuilder source = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                if (source.length() + count > MAX_IMPORT_BYTES) {
                    throw new IOException("Scripts are limited to 256 KiB.");
                }
                source.append(buffer, 0, count);
            }
            return source.toString();
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(savePendingScript);
        saveCurrentScript();
        if (cubeView != null) {
            cubeView.onPause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (cubeView != null) {
            cubeView.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(savePendingScript);
        runner.shutdownNow();
        super.onDestroy();
    }

    private static final class LineNumberEditText extends EditText {
        private Runnable scrollListener;

        LineNumberEditText(Context context) {
            super(context);
        }

        void setOnScrollListener(Runnable listener) {
            scrollListener = listener;
        }

        @Override
        protected void onScrollChanged(int horizontal, int vertical,
                int oldHorizontal, int oldVertical) {
            super.onScrollChanged(horizontal, vertical, oldHorizontal, oldVertical);
            if (scrollListener != null) {
                scrollListener.run();
            }
        }
    }
}
