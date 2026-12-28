package com.example.app;

import java.util.*;

/** Small JSON writer so the project needs no extra library. */
public class Json {
    public static String write(Object o) {
        if (o == null) return "null";
        if (o instanceof Number || o instanceof Boolean) return o.toString();
        if (o instanceof Map<?, ?> map) {
            StringJoiner j = new StringJoiner(",", "{", "}");
            map.forEach((k, v) -> j.add(write(k.toString()) + ":" + write(v)));
            return j.toString();
        }
        if (o instanceof Collection<?> list) {
            StringJoiner j = new StringJoiner(",", "[", "]");
            list.forEach(v -> j.add(write(v)));
            return j.toString();
        }
        StringBuilder b = new StringBuilder("\"");
        for (char c : o.toString().toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(' ');
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
