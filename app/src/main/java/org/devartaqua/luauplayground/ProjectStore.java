package org.devartaqua.luauplayground;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

final class ProjectStore {
    private static final String PREFERENCES = "playground";
    private static final String PROJECTS_KEY = "projects";
    private static final String ACTIVE_KEY = "active_project";
    private final SharedPreferences preferences;
    private final LinkedHashMap<String, String> scripts = new LinkedHashMap<>();
    private String activeName;

    ProjectStore(Context context, String defaultScript) {
        preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        load(defaultScript);
    }

    private void load(String defaultScript) {
        try {
            JSONObject stored = new JSONObject(preferences.getString(PROJECTS_KEY, "{}"));
            Iterator<String> names = stored.keys();
            while (names.hasNext()) {
                String name = names.next();
                Object value = stored.opt(name);
                if (value instanceof String && !name.trim().isEmpty()) {
                    scripts.put(name, (String) value);
                }
            }
        } catch (JSONException exception) {
            scripts.clear();
        }
        if (scripts.isEmpty()) {
            scripts.put("Example", defaultScript);
        }
        activeName = preferences.getString(ACTIVE_KEY, null);
        if (!scripts.containsKey(activeName)) {
            activeName = scripts.keySet().iterator().next();
        }
        persist();
    }

    ArrayList<String> names() {
        return new ArrayList<>(scripts.keySet());
    }

    String getActiveName() {
        return activeName;
    }

    String getActiveScript() {
        return scripts.get(activeName);
    }

    void saveActiveScript(String script) {
        scripts.put(activeName, script);
        persist();
    }

    void activate(String name) {
        if (scripts.containsKey(name)) {
            activeName = name;
            persist();
        }
    }

    String create(String requestedName, String script) {
        String name = uniqueName(requestedName);
        scripts.put(name, script);
        activeName = name;
        persist();
        return name;
    }

    String renameActive(String requestedName) {
        String name = requestedName == null ? "" : requestedName.trim();
        if (name.isEmpty() || name.equals(activeName)) {
            return activeName;
        }
        String available = uniqueName(name);
        String script = scripts.remove(activeName);
        scripts.put(available, script);
        activeName = available;
        persist();
        return activeName;
    }

    private String uniqueName(String requestedName) {
        String base = requestedName == null ? "" : requestedName.trim();
        if (base.isEmpty()) {
            base = "Untitled";
        }
        String candidate = base;
        int suffix = 2;
        while (scripts.containsKey(candidate)) {
            candidate = base + " " + suffix++;
        }
        return candidate;
    }

    private void persist() {
        JSONObject stored = new JSONObject();
        for (Map.Entry<String, String> entry : scripts.entrySet()) {
            try {
                stored.put(entry.getKey(), entry.getValue());
            } catch (JSONException exception) {
                throw new IllegalStateException("Could not save local scripts.", exception);
            }
        }
        preferences.edit()
                .putString(PROJECTS_KEY, stored.toString())
                .putString(ACTIVE_KEY, activeName)
                .apply();
    }
}
