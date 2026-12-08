package com.weekend.app.common;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;
import java.util.Locale;

public final class Tokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    /** No 0/O or 1/I/L, so a host can read the code out over the phone. */
    private static final char[] REFERENCE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();

    private Tokens() {
    }

    /** 32 random bytes, URL-safe: a login session's secret. Only its hash is stored. */
    public static String sessionToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Short lead code such as "WK-7QH3XM" put in the guest's WhatsApp message. */
    public static String leadReference() {
        return code("WK-", 6);
    }

    /** Booking code such as "BK-7QH3XM", shown to the guest and the host. */
    public static String bookingReference() {
        return code("BK-", 6);
    }

    /** Payment code such as "PAY-7QH3XM2K". */
    public static String paymentReference() {
        return code("PAY-", 8);
    }

    /** Six-digit login code. */
    public static String otp() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    /** Hex SHA-256, for storing login codes and session tokens without keeping the secret itself. */
    public static String sha256(String text) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String code(String prefix, int length) {
        StringBuilder sb = new StringBuilder(prefix);
        for (int i = 0; i < length; i++) {
            sb.append(REFERENCE_ALPHABET[RANDOM.nextInt(REFERENCE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    public static String slugify(String text) {
        String ascii = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String slug = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (slug.length() > 120) {
            slug = slug.substring(0, 120).replaceAll("-$", "");
        }
        return slug.isEmpty() ? "farmhouse" : slug;
    }
}
