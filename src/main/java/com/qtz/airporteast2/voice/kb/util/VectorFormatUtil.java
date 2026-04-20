package com.qtz.airporteast2.voice.kb.util;

import org.postgresql.util.PGobject;

import java.util.Locale;

public final class VectorFormatUtil {

    private VectorFormatUtil() {
    }

    public static PGobject toPgVector(double[] vector) {
        try {
            PGobject obj = new PGobject();
            obj.setType("vector");
            obj.setValue(format(vector));
            return obj;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create PG vector", e);
        }
    }

    public static String format(double[] vector) {
        if (vector == null || vector.length == 0) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder(vector.length * 8 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.8f", vector[i]));
        }
        sb.append(']');
        return sb.toString();
    }
}
