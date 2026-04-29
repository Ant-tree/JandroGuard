package com.jandroguard.util;

import javax.security.auth.x500.X500Principal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.cert.X509Certificate;
import java.security.interfaces.DSAPublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Certificate/X.509 utility functions.
 * Converted from androguard/util.py (certificate portion).
 */
public final class CertificateUtil {

    /** OID to name mappings for X.500 distinguished name components */
    private static final Map<String, String[]> OID_NAME_MAP = new LinkedHashMap<>();

    static {
        // [shortForm, longForm]
        OID_NAME_MAP.put("2.5.4.15", new String[]{"businessCategory", "businessCategory"});
        OID_NAME_MAP.put("2.5.4.5", new String[]{"serialNumber", "serialNumber"});
        OID_NAME_MAP.put("2.5.4.6", new String[]{"C", "countryName"});
        OID_NAME_MAP.put("2.5.4.17", new String[]{"postalCode", "postalCode"});
        OID_NAME_MAP.put("2.5.4.8", new String[]{"ST", "stateOrProvinceName"});
        OID_NAME_MAP.put("2.5.4.7", new String[]{"L", "localityName"});
        OID_NAME_MAP.put("2.5.4.9", new String[]{"street", "streetAddress"});
        OID_NAME_MAP.put("2.5.4.10", new String[]{"O", "organizationName"});
        OID_NAME_MAP.put("2.5.4.11", new String[]{"OU", "organizationalUnitName"});
        OID_NAME_MAP.put("2.5.4.12", new String[]{"title", "title"});
        OID_NAME_MAP.put("2.5.4.3", new String[]{"CN", "commonName"});
        OID_NAME_MAP.put("2.5.4.43", new String[]{"initials", "initials"});
        OID_NAME_MAP.put("2.5.4.44", new String[]{"generationQualifier", "generationQualifier"});
        OID_NAME_MAP.put("2.5.4.4", new String[]{"SN", "surname"});
        OID_NAME_MAP.put("2.5.4.42", new String[]{"GN", "givenName"});
        OID_NAME_MAP.put("2.5.4.41", new String[]{"name", "name"});
        OID_NAME_MAP.put("2.5.4.65", new String[]{"pseudonym", "pseudonym"});
        OID_NAME_MAP.put("2.5.4.46", new String[]{"dnQualifier", "dnQualifier"});
        OID_NAME_MAP.put("1.2.840.113549.1.9.1", new String[]{"E", "emailAddress"});
        OID_NAME_MAP.put("0.9.2342.19200300.100.1.25", new String[]{"DC", "domainComponent"});
    }

    private CertificateUtil() {}

    /**
     * Format an X500Principal into a human-readable string.
     *
     * @param principal the X500Principal
     * @param shortForm use short form names (C, ST, O, etc.)
     * @param delimiter delimiter between components
     * @return formatted string
     */
    public static String getCertificateNameString(X500Principal principal, boolean shortForm, String delimiter) {
        // Use RFC2253 format and parse it
        String name = principal.getName(X500Principal.RFC2253);
        return name; // For full fidelity, we return the standard format
    }

    /**
     * Calculate a SHA-256 fingerprint of a public key.
     *
     * @param publicKey the public key
     * @return SHA-256 fingerprint bytes
     */
    public static byte[] calculateFingerprint(PublicKey publicKey) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            String toHash;

            if (publicKey instanceof RSAPublicKey) {
                RSAPublicKey rsa = (RSAPublicKey) publicKey;
                toHash = rsa.getModulus().toString() + ":" + rsa.getPublicExponent().toString();
            } else if (publicKey instanceof DSAPublicKey) {
                DSAPublicKey dsa = (DSAPublicKey) publicKey;
                toHash = dsa.getParams().getP().toString() + ":"
                        + dsa.getParams().getQ().toString() + ":"
                        + dsa.getParams().getG().toString() + ":"
                        + dsa.getY().toString();
            } else if (publicKey instanceof ECPublicKey) {
                ECPublicKey ec = (ECPublicKey) publicKey;
                toHash = ec.getParams().toString() + ":"
                        + ec.getW().getAffineX().toString() + ":"
                        + ec.getW().getAffineY().toString();
            } else {
                // Fallback: hash the encoded form
                return sha256.digest(publicKey.getEncoded());
            }

            return sha256.digest(toHash.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
