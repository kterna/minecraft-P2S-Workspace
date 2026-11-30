package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Observe only layout/state from the workbench; input text and callbacks are never returned. */
final class WorkbenchObserver {
    private WorkbenchObserver() { }

    private static Object value(Object target, String field) throws ReflectiveOperationException {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return f.get(target);
    }

    static JsonObject state(Object screen) {
        JsonObject out = new JsonObject();
        if (screen == null || !screen.getClass().getName().equals("com.p2s.P2SWorkbenchScreen")) return out;
        try {
            for (String field : List.of("tab", "appliedPath", "filePath")) out.addProperty(field, value(screen,field).toString());
            for (String field : List.of("collapsed", "menuOpen", "diffOpen", "discardOpen")) out.addProperty(field, (boolean)value(screen,field));
            for (String field : List.of("chatScroll","reviewScroll","fileScroll","reviewContentHeight","chatContentHeight")) out.addProperty(field, (Number)value(screen,field));
            Method panel = screen.getClass().getDeclaredMethod("panelWidth");
            panel.setAccessible(true);
            out.addProperty("panelWidth", (Integer)panel.invoke(screen));
            JsonArray bounds = new JsonArray();
            for (Object hit : (List<?>)value(screen,"hits")) {
                JsonArray b = new JsonArray();
                for (String key : List.of("x1","y1","x2","y2")) b.add((Integer)value(hit,key));
                bounds.add(b);
            }
            out.add("hits", bounds);
        } catch (ReflectiveOperationException error) {
            out.addProperty("observationError",error.getClass().getSimpleName() + ": " + error.getMessage());
        }
        return out;
    }
}
