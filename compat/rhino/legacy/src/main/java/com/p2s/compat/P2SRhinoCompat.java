package com.p2s.compat;

import org.mozilla.javascript.ast.AstNode;
import org.mozilla.javascript.ast.ObjectProperty;

/** Rhino AST compatibility helpers for Rhino 1.7.x (Java 8). */
public final class P2SRhinoCompat {
    private P2SRhinoCompat() {
    }

    public static AstNode propertyKey(ObjectProperty property) {
        return property.getLeft();
    }
}
