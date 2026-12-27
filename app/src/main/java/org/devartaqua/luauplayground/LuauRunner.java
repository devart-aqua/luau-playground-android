package org.devartaqua.luauplayground;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class LuauRunner {
    static {
        System.loadLibrary("luau_native");
    }

    private LuauRunner() {
    }

    static Result runScript(String source) throws JSONException {
        JSONObject response = new JSONObject(runNative(source));
        JSONArray parts = response.getJSONArray("parts");
        float[] scene = new float[parts.length() * 9];
        for (int index = 0; index < parts.length(); index++) {
            JSONObject part = parts.getJSONObject(index);
            int offset = index * 9;
            copyVector(part.getJSONArray("position"), scene, offset);
            copyVector(part.getJSONArray("size"), scene, offset + 3);
            copyVector(part.getJSONArray("color"), scene, offset + 6);
        }
        return new Result(response.getString("output"), scene);
    }

    private static void copyVector(JSONArray vector, float[] target, int offset)
            throws JSONException {
        for (int index = 0; index < 3; index++) {
            target[offset + index] = (float) vector.getDouble(index);
        }
    }

    private static native String runNative(String source);

    static final class Result {
        final String output;
        final float[] parts;

        Result(String output, float[] parts) {
            this.output = output;
            this.parts = parts;
        }
    }
}
