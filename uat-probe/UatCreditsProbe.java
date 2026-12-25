package uat;

/** UAT v6 credits test: a tiny change so Niro PR Review runs once. Safe to close. */
public final class UatCreditsProbe {
    private UatCreditsProbe() {}

    public static int add(int a, int b) {
        return a + b;
    }

    public static int twice(int a) {
        return add(a, a);
    }
}
