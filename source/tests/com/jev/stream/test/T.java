package com.jev.stream.test;

import java.util.ArrayList;
import java.util.List;

/** 极简断言框架。不引第三方依赖，保证纯 JDK 可跑。 */
public final class T {

    public static final class Case {
        public final String name;
        public final boolean ok;
        public final String detail;

        Case(String name, boolean ok, String detail) {
            this.name = name;
            this.ok = ok;
            this.detail = detail;
        }
    }

    private static final List<Case> CASES = new ArrayList<Case>();
    private static String group = "";

    private T() {
    }

    public static void group(String g) {
        group = g;
        System.out.println("\n== " + g);
    }

    public static void ok(String name, boolean cond, String detail) {
        CASES.add(new Case(group + " / " + name, cond, detail));
        System.out.println((cond ? "  PASS  " : "  FAIL  ") + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
    }

    public static void eq(String name, Object expect, Object actual) {
        boolean c = expect == null ? actual == null : expect.equals(actual);
        ok(name, c, "expect=" + expect + " actual=" + actual);
    }

    public static void eqLong(String name, long expect, long actual) {
        ok(name, expect == actual, "expect=" + expect + " actual=" + actual);
    }

    public static void near(String name, double expect, double actual, double tol) {
        ok(name, Math.abs(expect - actual) <= tol,
                "expect=" + expect + " actual=" + actual + " tol=" + tol);
    }

    public static void gt(String name, double a, double b) {
        ok(name, a > b, a + " > " + b);
    }

    public static void ge(String name, double a, double b) {
        ok(name, a >= b, a + " >= " + b);
    }

    public static void lt(String name, double a, double b) {
        ok(name, a < b, a + " < " + b);
    }

    public static int failures() {
        int n = 0;
        for (Case c : CASES) {
            if (!c.ok) {
                n++;
            }
        }
        return n;
    }

    public static int total() {
        return CASES.size();
    }

    public static List<Case> cases() {
        return CASES;
    }

    public static void summary() {
        System.out.println("\n================================");
        System.out.println("  total " + total() + " · passed " + (total() - failures()) + " · failed " + failures());
        System.out.println("================================");
        for (Case c : CASES) {
            if (!c.ok) {
                System.out.println("  FAILED: " + c.name + "  " + c.detail);
            }
        }
    }
}
