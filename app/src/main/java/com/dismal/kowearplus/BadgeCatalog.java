package com.dismal.kowearplus;

import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;


final class BadgeCatalog {
    private static final String LEGACY_FILE = "badge_file";
    private static final String LEGACY_SELECTED = "badge_selected";
    private static final String LIST = "badge_faces";
    private static final String SELECTED = "badge_active";
    private String active;
    private final ArrayList<String> names;
    private final SharedPreferences prefs;

    BadgeCatalog(SharedPreferences sharedPreferences) {
        this.prefs = sharedPreferences;
        String legacyFile = sharedPreferences.getString(LEGACY_FILE, "");
        ArrayList<String> parsedNames = parse(sharedPreferences.getString(LIST, legacyFile));
        this.names = parsedNames;
        String selectedName = sharedPreferences.getString(SELECTED, sharedPreferences.getBoolean(LEGACY_SELECTED, false) ? legacyFile : "");
        this.active = parsedNames.contains(selectedName) ? selectedName : "";
        save();
    }

    static boolean validName(String name) {
        return name != null && name.matches("badge-[A-Za-z0-9-]+\\.(video|media)");
    }

    static ArrayList<String> parse(String serializedNames) {
        LinkedHashSet uniqueNames = new LinkedHashSet();
        for (String name : serializedNames.split("\n")) {
            if (validName(name)) {
                uniqueNames.add(name);
            }
        }
        return new ArrayList<>(uniqueNames);
    }

    List<String> snapshot() {
        return new ArrayList(this.names);
    }

    String active() {
        return this.active;
    }

    boolean contains(String name) {
        return this.names.contains(name);
    }

    void select(String name) {
        if (!this.names.contains(name)) {
            name = "";
        }
        this.active = name;
        save();
    }

    void importAndSelect(String oldName, String newName) {
        if (!validName(newName)) {
            throw new IllegalArgumentException("Invalid filename");
        }
        int existingIndex = this.names.indexOf(oldName);
        ArrayList<String> names = this.names;
        if (existingIndex < 0) {
            names.add(newName);
        } else {
            names.set(existingIndex, newName);
        }
        this.active = newName;
        save();
    }

    void delete(String name) {
        if (this.names.remove(name)) {
            if (this.active.equals(name)) {
                this.active = "";
            }
            save();
        }
    }

    private void save() {
        StringBuilder builder = new StringBuilder();
        for (String name : this.names) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(name);
        }
        this.prefs.edit().putString(LIST, builder.toString()).putString(SELECTED, this.active).putString(LEGACY_FILE, (!this.active.isEmpty() || this.names.isEmpty()) ? this.active : this.names.get(0)).putBoolean(LEGACY_SELECTED, !this.active.isEmpty()).apply();
    }
}
