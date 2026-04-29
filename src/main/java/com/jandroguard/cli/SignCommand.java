package com.jandroguard.cli;

import com.jandroguard.core.apk.APK;

import java.io.ByteArrayInputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code java -jar JandroGuard.jar sign <apk>}
 *
 * <p>Mirrors {@code androguard sign}: prints fingerprints (and optionally
 * subject info) for every certificate embedded in an APK – V1
 * (META-INF/*.RSA|DSA|EC), V2, V3 and V3.1.</p>
 */
final class SignCommand implements Subcommand {

    private static final String[] DEFAULT_HASHES = {"md5", "sha1", "sha256"};
    private static final String[] ALL_HASHES = {"md5", "sha1", "sha256", "sha512"};

    @Override
    public String shortDescription() {
        return "Print fingerprint(s) of every signing certificate inside an APK.";
    }

    @Override
    public void printUsage(PrintStream out) {
        out.println("Usage: java -jar JandroGuard.jar sign [options] <APK>");
        out.println();
        out.println("Options (mirrored from `androguard sign`):");
        out.println("      --hash ALGO       Hash algorithm to print (md5 | sha1 | sha256 | sha512).");
        out.println("                        Default: prints md5, sha1 and sha256.");
        out.println("      --all             Print all four hashes (md5/sha1/sha256/sha512).");
        out.println("      --show            Also print the certificate subject + issuer + validity.");
        out.println("  -h, --help            Show this help.");
    }

    @Override
    public int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String hashOnly = null;
        boolean all = false;
        boolean show = false;
        String input = null;

        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h":
                case "--help":  printUsage(out); return 0;
                case "--hash":  hashOnly = takeValue(args, ++i, a); break;
                case "--all":   all = true; break;
                case "--show":  show = true; break;
                default:
                    if (a.startsWith("-")) throw new UsageException("Unknown option: " + a);
                    if (input != null) throw new UsageException("Only one APK accepted.");
                    input = a;
            }
        }
        if (input == null) throw new UsageException("Missing APK argument.");

        String[] hashes;
        if (hashOnly != null) {
            hashes = new String[]{hashOnly.toLowerCase(Locale.ROOT)};
        } else if (all) {
            hashes = ALL_HASHES;
        } else {
            hashes = DEFAULT_HASHES;
        }

        // Bypass JandroGuard.fromAPK so we don't pay the full DEX parse +
        // createXref cost just to print certificate fingerprints.  All the
        // signing data lives in the zip + APK signing blocks; no bytecode
        // analysis is needed.
        APK apk;
        try {
            apk = new APK(Files.readAllBytes(Paths.get(input)));
        } catch (Exception e) {
            err.println("Not an APK or unreadable: " + input + " (" + e.getMessage() + ")");
            return 1;
        }

        Map<String, List<byte[]>> bySource = new LinkedHashMap<>();
        bySource.put("v1", v1Certificates(apk));
        bySource.put("v2", apk.getCertificatesDerV2());
        bySource.put("v3", apk.getCertificatesDerV3());
        bySource.put("v3.1", apk.getCertificatesDerV31());

        boolean any = false;
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        for (Map.Entry<String, List<byte[]>> e : bySource.entrySet()) {
            List<byte[]> ders = e.getValue();
            if (ders == null || ders.isEmpty()) continue;
            any = true;
            out.println("[" + e.getKey() + "] " + ders.size()
                    + " certificate(s):");
            int idx = 0;
            for (byte[] der : ders) {
                idx++;
                X509Certificate cert;
                try {
                    cert = (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(der));
                } catch (Exception ex) {
                    out.println("  #" + idx + " (failed to parse: " + ex.getMessage() + ")");
                    continue;
                }
                out.println("  Certificate #" + idx);
                if (show) {
                    out.println("    subject  : " + cert.getSubjectX500Principal().getName());
                    out.println("    issuer   : " + cert.getIssuerX500Principal().getName());
                    out.println("    not before: " + cert.getNotBefore());
                    out.println("    not after : " + cert.getNotAfter());
                    out.println("    serial   : " + cert.getSerialNumber().toString(16));
                }
                for (String h : hashes) {
                    out.println("    " + h.toLowerCase(Locale.ROOT) + ": " + hex(digest(h, der)));
                }
            }
        }
        if (!any) {
            out.println("No signing certificates found.");
        }
        return 0;
    }

    /** v1 certs are PKCS#7 SignedData blobs.  Parse via the JCE. */
    private static List<byte[]> v1Certificates(APK apk) {
        List<byte[]> result = new ArrayList<>();
        try {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            for (byte[] sigBlob : apk.getSignatures()) {
                try {
                    for (Object cert : cf.generateCertificates(
                            new ByteArrayInputStream(sigBlob))) {
                        if (cert instanceof X509Certificate) {
                            result.add(((X509Certificate) cert).getEncoded());
                        }
                    }
                } catch (Exception ignored) {
                    // Some signatures embed multiple certificates inside a
                    // PKCS#7 envelope; skip blobs we cannot parse.
                }
            }
        } catch (Exception ignored) {
            // No CertificateFactory – nothing we can do.
        }
        return result;
    }

    private static byte[] digest(String algo, byte[] data) {
        try {
            String name = algo.toUpperCase(Locale.ROOT);
            // Normalise common aliases to the names JCE expects.
            if (name.equals("SHA1")) name = "SHA-1";
            else if (name.equals("SHA256")) name = "SHA-256";
            else if (name.equals("SHA512")) name = "SHA-512";
            return MessageDigest.getInstance(name).digest(data);
        } catch (Exception e) {
            throw new RuntimeException("Hash not available: " + algo, e);
        }
    }

    private static String hex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }

    private static String takeValue(String[] args, int idx, String flag) {
        if (idx >= args.length) throw new UsageException("Flag " + flag + " expects a value.");
        return args[idx];
    }
}
