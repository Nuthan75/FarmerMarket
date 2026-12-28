package com.example.app;

import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** PINs are stored as salted PBKDF2 hashes, never as plain text. */
public class Security {
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String hash(String pin) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt) + ":" + derive(pin, salt);
    }

    public static boolean matches(String pin, String stored) {
        String[] parts = stored.split(":");
        return MessageDigest.isEqual(derive(pin, Base64.getDecoder().decode(parts[0])).getBytes(), parts[1].getBytes());
    }

    private static String derive(String pin, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 65536, 256);
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(key);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String random(int length) {
        String letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < length; i++) s.append(letters.charAt(RANDOM.nextInt(letters.length())));
        return s.toString();
    }
}
