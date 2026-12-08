package com.blackice.bc1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Ordered import draft. Choosing a source never changes the project or the timeline. */
final class ImportSelection {
    static final class Item {
        final String uri, name, kind;

        Item(String uri, String name, String kind) {
            this.uri = uri;
            this.name = name == null || name.isBlank() ? "Selected file" : name;
            this.kind = kind == null ? "File" : kind;
        }
    }

    private final LinkedHashMap<String, Item> selected = new LinkedHashMap<>();
    private final int limit;

    ImportSelection(int limit) {
        this.limit = limit;
    }

    boolean contains(String uri) {
        return selected.containsKey(uri);
    }

    /** Returns false for an existing URI, invalid input, or a full draft. */
    boolean add(String uri, String name, String kind) {
        if (uri == null || uri.isBlank() || selected.containsKey(uri) || selected.size() >= limit) return false;
        selected.put(uri, new Item(uri, name, kind));
        return true;
    }

    void metadata(String uri, String name, String kind) {
        if (selected.containsKey(uri)) selected.put(uri, new Item(uri, name, kind));
    }

    boolean remove(String uri) {
        return selected.remove(uri) != null;
    }

    void clear() {
        selected.clear();
    }

    int size() {
        return selected.size();
    }

    List<Item> items() {
        return new ArrayList<>(selected.values());
    }

    List<String> uris() {
        return new ArrayList<>(selected.keySet());
    }
}
