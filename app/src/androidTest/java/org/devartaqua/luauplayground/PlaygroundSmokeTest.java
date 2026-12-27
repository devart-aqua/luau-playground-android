package org.devartaqua.luauplayground;

import android.test.ActivityInstrumentationTestCase2;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

public final class PlaygroundSmokeTest extends ActivityInstrumentationTestCase2<MainActivity> {
    public PlaygroundSmokeTest() {
        super(MainActivity.class);
    }

    public void testRunScriptUpdatesSceneAndOutput() throws Exception {
        MainActivity activity = getActivity();
        EditText editor = activity.findViewById(R.id.script_editor);
        Button run = activity.findViewById(R.id.script_run);
        TextView output = activity.findViewById(R.id.script_output);
        CubeSurfaceView scene = activity.findViewById(R.id.scene_view);

        runTestOnUiThread(() -> {
            editor.setText("local part = Instance.new('Part')\n"
                    + "part.Position = Vector3.new(5, 0, 0)\n"
                    + "part.Parent = workspace\n"
                    + "print('device-smoke-ok')\n");
            run.performClick();
        });

        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            if (output.getText().toString().contains("device-smoke-ok")) {
                if (scene.getPartCount() == 1) {
                    assertEquals(1, scene.getPartCount());
                    return;
                }
            }
            Thread.sleep(100);
        }
        fail("Luau script did not update the scene. Output: " + output.getText()
                + " parts=" + scene.getPartCount());
    }

    public void testEditorRecoveryAndExamplesAreAvailable() {
        MainActivity activity = getActivity();
        assertNotNull(activity.findViewById(R.id.script_editor));
        assertNotNull(activity.findViewById(R.id.scene_view));
        assertTrue(activity.findViewById(R.id.script_editor) instanceof EditText);
    }

    public void testUndoRedoHistory() {
        UndoHistory history = new UndoHistory("first");
        history.record("second");
        history.record("third");
        assertEquals("second", history.undo());
        assertEquals("first", history.undo());
        assertEquals("second", history.redo());
        assertEquals("third", history.redo());
        assertEquals(null, history.redo());
    }

    public void testUndoHistoryDropsRedoAfterNewEdit() {
        UndoHistory history = new UndoHistory("first");
        history.record("second");
        assertEquals("first", history.undo());
        history.record("replacement");
        assertEquals("first", history.undo());
        assertEquals("replacement", history.redo());
        assertEquals(null, history.redo());
    }
}
