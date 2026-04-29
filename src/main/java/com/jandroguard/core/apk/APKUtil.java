package com.jandroguard.core.apk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jandroguard.core.axml.AXMLParser;
import com.jandroguard.core.axml.ARSCParser;
import com.jandroguard.core.axml.ValueFormatter;

import static com.jandroguard.core.axml.AXMLConstants.*;

import java.io.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Utility functions for APK processing.
 */
public final class APKUtil {

    private static final Logger logger = LoggerFactory.getLogger(APKUtil.class);

    private APKUtil() {}

    /**
     * Ensure incoming value is always the final resolved value, not a resId.
     *
     * <p>Androguard will sometimes return the Android "resId" (Resource ID)
     * instead of the actual value. This checks whether the value is actually a
     * resId, then performs the Android Resource lookup as needed.</p>
     *
     * @param packageName the package name
     * @param arsc        the ARSC parser
     * @param value       the value to resolve
     * @return the final Android Resource value
     */
    public static String ensureFinalValue(String packageName, ARSCParser arsc, String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }

        if (value.charAt(0) == '@') {
            try {
                int resId = Integer.parseInt("0x" + value.substring(1), 16);
                // Attempt to resolve through ARSC
                Integer resolved = arsc.getResIdByKey(packageName, null, null);
                if (resolved != null) {
                    return String.valueOf(resolved);
                }
            } catch (IllegalArgumentException e) {
                // Not a valid resId, return as-is
            }
        }
        return value;
    }

    /**
     * Read (appId, versionCode, versionName) from an APK file.
     *
     * <p>This performs quick binary XML parsing to extract just the manifest
     * attributes needed, without fully parsing the APK.</p>
     *
     * @param apkFile path to the APK file
     * @return an APKId containing appId, versionCode, and versionName
     * @throws RuntimeException if the manifest is malformed
     */
    public static APKId getApkId(String apkFile) {
        logger.debug("GET_APKID");

        File file = new File(apkFile);
        if (!file.exists()) {
            logger.error("'{}' does not exist!", apkFile);
            return new APKId(null, null, null);
        }

        String appId = null;
        String versionCode = null;
        String versionName = null;

        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry manifestEntry = zip.getEntry("AndroidManifest.xml");
            if (manifestEntry == null) {
                throw new RuntimeException("AndroidManifest.xml not found in " + apkFile);
            }

            byte[] manifestData;
            try (InputStream is = zip.getInputStream(manifestEntry)) {
                manifestData = is.readAllBytes();
            }

            AXMLParser axml = new AXMLParser(manifestData);
            int count = 0;
            while (axml.isValid()) {
                int type = axml.next();
                count++;

                if (type == START_TAG) {
                    for (int i = 0; i < axml.getAttributeCount(); i++) {
                        String name = axml.getAttributeName(i);
                        int valueType = axml.getAttributeValueType(i);
                        int valueData = axml.getAttributeValueData(i);
                        final int idx = i;
                        String value = ValueFormatter.formatValue(
                                valueType, valueData,
                                x -> axml.getAttributeValue(idx));

                        if (appId == null && "package".equals(name)) {
                            appId = value;
                        } else if (versionCode == null && "versionCode".equals(name)) {
                            if (value != null && value.startsWith("0x")) {
                                versionCode = String.valueOf(Integer.parseInt(value.substring(2), 16));
                            } else {
                                versionCode = value;
                            }
                        } else if (versionName == null && "versionName".equals(name)) {
                            versionName = value;
                        }
                    }

                    if ("manifest".equals(axml.getName())) {
                        break;
                    }
                } else if (type == END_TAG || type == TEXT || type == END_DOCUMENT) {
                    throw new RuntimeException(
                            apkFile + ": <manifest> must be the first element in AndroidManifest.xml");
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to read APK: " + apkFile, e);
        }

        // If versionName is not resolved, do full parse
        if (versionName == null || versionName.isEmpty() || versionName.charAt(0) == '@') {
            APK a = new APK(apkFile);
            ARSCParser resources = a.getAndroidResources();
            if (resources != null) {
                versionName = ensureFinalValue(
                        a.getPackage(), resources, a.getAndroidVersionName());
            }
            a.close();
        }

        if (versionName == null) {
            versionName = "";
        }
        // Strip null bytes
        versionName = versionName.replace("\0", "");

        return new APKId(appId, versionCode, versionName);
    }

    /**
     * Holds the triplet (appId, versionCode, versionName) extracted from an APK.
     */
    public static class APKId {
        private final String appId;
        private final String versionCode;
        private final String versionName;

        public APKId(String appId, String versionCode, String versionName) {
            this.appId = appId;
            this.versionCode = versionCode;
            this.versionName = versionName;
        }

        public String getAppId() { return appId; }
        public String getVersionCode() { return versionCode; }
        public String getVersionName() { return versionName; }

        @Override
        public String toString() {
            return String.format("APKId{appId='%s', versionCode='%s', versionName='%s'}",
                    appId, versionCode, versionName);
        }
    }
}
