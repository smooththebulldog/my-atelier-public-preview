package fr.atelier.mobile;

final class KeySelection {
    // ACTION_OPEN_DOCUMENT with EXTRA_LOCAL_ONLY. Android grants access to the
    // selected URI. Downloads and OEM providers have different authorities.
    static boolean accepts(String scheme, String authority) {
        return "content".equals(scheme) && authority != null && !authority.trim().isEmpty();
    }
}
