package fr.atelier.mobile;

final class LocalReleasePolicy {
    static void check(String pkg, long installed, long code, String version,
                      String expected, String actual) {
        if (!"fr.atelier.mobile".equals(pkg))
            throw new IllegalArgumentException("Cet APK ne correspond pas à Atelier.");
        if (code <= installed || code > 2100000000L || !("0.5."+(code-49)).equals(version))
            throw new IllegalArgumentException("Version incompatible ou déjà installée.");
        if (expected==null || !expected.matches("[a-fA-F0-9]{64}") || !expected.equalsIgnoreCase(actual))
            throw new IllegalArgumentException("Empreinte SHA-256 incorrecte.");
    }
}
