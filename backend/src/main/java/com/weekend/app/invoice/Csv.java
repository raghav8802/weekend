package com.weekend.app.invoice;

/** CSV cells that open safely in Excel: quoted, and never read as formulas. */
public final class Csv {

    private Csv() {
    }

    public static String cell(String v) {
        if (v == null) {
            return "";
        }
        String s = v;
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
