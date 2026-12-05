package com.p2s;

import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Compact JSON form for undo/redo world snapshots: {@code {"palette":[state...],"xyz":[x,y,z,...],"s":[i...]}}
 * instead of one {@code {"x","y","z","state"}} object per block. Reads both the compact form and the legacy
 * array of objects, so older project files keep loading.
 */
public final class WorldSnapshotListAdapter extends TypeAdapter<List<ProjectPersistence.WorldBlockSnapshot>> {
    @Override
    public void write(JsonWriter out, List<ProjectPersistence.WorldBlockSnapshot> value) throws IOException {
        if (value == null) {
            out.nullValue();
            return;
        }
        List<String> palette = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        int[] ids = new int[value.size()];
        int n = 0;
        for (ProjectPersistence.WorldBlockSnapshot snap : value) {
            if (snap == null) {
                continue;
            }
            String state = snap.state == null ? "" : snap.state;
            Integer id = index.get(state);
            if (id == null) {
                id = palette.size();
                palette.add(state);
                index.put(state, id);
            }
            ids[n++] = id;
        }
        out.beginObject();
        out.name("palette").beginArray();
        for (String state : palette) {
            out.value(state);
        }
        out.endArray();
        out.name("xyz").beginArray();
        for (ProjectPersistence.WorldBlockSnapshot snap : value) {
            if (snap != null) {
                out.value(snap.x).value(snap.y).value(snap.z);
            }
        }
        out.endArray();
        out.name("s").beginArray();
        for (int i = 0; i < n; i++) {
            out.value(ids[i]);
        }
        out.endArray();
        out.endObject();
    }

    @Override
    public List<ProjectPersistence.WorldBlockSnapshot> read(JsonReader in) throws IOException {
        JsonToken token = in.peek();
        if (token == JsonToken.NULL) {
            in.nextNull();
            return null;
        }
        List<ProjectPersistence.WorldBlockSnapshot> out = new ArrayList<>();
        if (token == JsonToken.BEGIN_ARRAY) {
            readLegacy(in, out);
            return out;
        }
        List<String> palette = new ArrayList<>();
        List<Integer> xyz = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        in.beginObject();
        while (in.hasNext()) {
            String name = in.nextName();
            if ("palette".equals(name)) {
                in.beginArray();
                while (in.hasNext()) {
                    palette.add(in.peek() == JsonToken.NULL ? nullString(in) : in.nextString());
                }
                in.endArray();
            } else if ("xyz".equals(name) || "s".equals(name)) {
                List<Integer> target = "xyz".equals(name) ? xyz : ids;
                in.beginArray();
                while (in.hasNext()) {
                    target.add(in.nextInt());
                }
                in.endArray();
            } else {
                in.skipValue();
            }
        }
        in.endObject();
        int count = Math.min(xyz.size() / 3, ids.size());
        for (int i = 0; i < count; i++) {
            int id = ids.get(i);
            String state = id >= 0 && id < palette.size() ? palette.get(id) : "minecraft:air";
            out.add(new ProjectPersistence.WorldBlockSnapshot(xyz.get(i * 3), xyz.get(i * 3 + 1), xyz.get(i * 3 + 2), state));
        }
        return out;
    }

    private static String nullString(JsonReader in) throws IOException {
        in.nextNull();
        return "";
    }

    private static void readLegacy(JsonReader in, List<ProjectPersistence.WorldBlockSnapshot> out) throws IOException {
        in.beginArray();
        while (in.hasNext()) {
            if (in.peek() != JsonToken.BEGIN_OBJECT) {
                in.skipValue();
                continue;
            }
            ProjectPersistence.WorldBlockSnapshot snap = new ProjectPersistence.WorldBlockSnapshot();
            in.beginObject();
            while (in.hasNext()) {
                String name = in.nextName();
                if (in.peek() == JsonToken.NULL) {
                    in.nextNull();
                    continue;
                }
                switch (name) {
                    case "x": snap.x = in.nextInt(); break;
                    case "y": snap.y = in.nextInt(); break;
                    case "z": snap.z = in.nextInt(); break;
                    case "state": snap.state = in.nextString(); break;
                    default: in.skipValue(); break;
                }
            }
            in.endObject();
            out.add(snap);
        }
        in.endArray();
    }
}
