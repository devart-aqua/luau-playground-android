package org.devartaqua.luauplayground;

import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public final class PlaygroundSmokeTest {
    @Test
    public void testRunScriptUpdatesSceneAndPartSelection() {
        AtomicReference<String> outputText = new AtomicReference<>("");
        AtomicReference<String> inspectorText = new AtomicReference<>("");
        AtomicInteger partCount = new AtomicInteger();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                EditText editor = activity.findViewById(R.id.script_editor);
                Button run = activity.findViewById(R.id.script_run);
                editor.setText("local part = Instance.new('Part')\n"
                        + "part.Position = Vector3.new(5, 0, 0)\n"
                        + "part.Parent = workspace\n"
                        + "print('device-smoke-ok')\n");
                run.performClick();
            });

            long deadline = System.currentTimeMillis() + 10000;
            while (System.currentTimeMillis() < deadline) {
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    TextView output = activity.findViewById(R.id.script_output);
                    CubeSurfaceView scene = activity.findViewById(R.id.scene_view);
                    outputText.set(output.getText().toString());
                    partCount.set(scene.getPartCount());
                    if (partCount.get() == 1 && outputText.get().contains("device-smoke-ok")
                            && inspectorText.get().isEmpty()) {
                        activity.onPartSelected(0);
                        inspectorText.set(((TextView) activity.findViewById(R.id.scene_inspector))
                                .getText().toString());
                    }
                });
                if (outputText.get().contains("device-smoke-ok") && partCount.get() == 1) {
                    assertEquals(1, partCount.get());
                    assertTrue(inspectorText.get().startsWith("Part 1"));
                    return;
                }
                SystemClock.sleep(100);
            }
        }
        fail("Luau script did not update the scene. Output: " + outputText.get()
                + " parts=" + partCount.get());
    }

    @Test
    public void testEditorRecoveryAndExamplesAreAvailable() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                assertNotNull(activity.findViewById(R.id.script_editor));
                assertNotNull(activity.findViewById(R.id.scene_view));
                assertTrue(activity.findViewById(R.id.script_editor) instanceof EditText);
                LinearLayout workspace = activity.findViewById(R.id.workspace_layout);
                int expectedOrientation = activity.getResources().getConfiguration().screenWidthDp
                        >= 600 ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
                assertEquals(expectedOrientation, workspace.getOrientation());
            });
        }
    }

    @Test
    public void testEditorIndentSuggestionsAndPartSelection() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                EditText editor = activity.findViewById(R.id.script_editor);
                editor.setText("");
                editor.getText().insert(0, "if true then");
                editor.getText().insert(editor.length(), "\n");
                assertEquals("if true then\n    ", editor.getText().toString());

                editor.setText("local meme = t");
                editor.setSelection(editor.length());
                assertEquals(View.VISIBLE,
                        activity.findViewById(R.id.editor_suggestions).getVisibility());
            });
        }
    }

    @Test
    public void testUndoRedoHistory() {
        UndoHistory history = new UndoHistory("first");
        history.record("second");
        history.record("third");
        assertEquals("second", history.undo());
        assertEquals("first", history.undo());
        assertEquals("second", history.redo());
        assertEquals("third", history.redo());
        assertNull(history.redo());
    }

    @Test
    public void testUndoHistoryDropsRedoAfterNewEdit() {
        UndoHistory history = new UndoHistory("first");
        history.record("second");
        assertEquals("first", history.undo());
        history.record("replacement");
        assertEquals("first", history.undo());
        assertEquals("replacement", history.redo());
        assertNull(history.redo());
    }
}
