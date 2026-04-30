package com.jandroguard.core.apk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.jandroguard.core.axml.AXMLPrinter;
import com.jandroguard.core.axml.ARSCParser;
import com.jandroguard.core.axml.ARSCResTableConfig;
import com.jandroguard.core.axml.ARSCResTableEntry;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

import static com.jandroguard.core.apk.APKSignatureScheme.*;

/**
 * Main APK handler class. Provides access to all elements in an APK file.
 *
 * <p>Usage:</p>
 * <pre>
 *   APK apk = new APK("/path/to/file.apk");
 *   if (apk.isValidAPK()) {
 *       System.out.println(apk.getPackage());
 *       System.out.println(apk.getActivities());
 *   }
 * </pre>
 */
public class APK {

    private static final Logger logger = LoggerFactory.getLogger(APK.class);

    public static final String NS_ANDROID_URI = "http://schemas.android.com/apk/res/android";
    /**
     * Prefix used by AXMLPrinter when serialising attributes from the
     * Android namespace.  Keep this in sync with that writer: the DOM
     * stores attributes as {@code "android:name"} (qualified name with
     * prefix), <em>not</em> in Clark notation, because the parser is
     * created with the default (non-namespace-aware) DocumentBuilder.
     * Any lookup that uses {@link #ns(String)} therefore produces the
     * exact qualified name the DOM has.
     */
    public static final String NS_ANDROID = "android:";

    private static final Pattern DEX_RE = Pattern.compile("^classes(\\d*)\\.dex$");
    private static final Pattern SIGNATURE_EXPR = Pattern.compile("\\AMETA-INF/(?s:.)*\\.(DSA|EC|RSA)\\Z");

    // Instance fields
    private String filename;
    private byte[] rawBytes;
    private String sha256;

    private final Map<String, AXMLPrinter> axml = new LinkedHashMap<>();
    private final Map<String, Document> xml = new LinkedHashMap<>();
    private final Map<String, ARSCParser> arsc = new LinkedHashMap<>();

    private String packageName = "";
    private final Map<String, String> androidVersion = new HashMap<>();
    private final List<String> permissions = new ArrayList<>();
    private final List<UsesPermission> usesPermissions = new ArrayList<>();
    private final Map<String, Map<String, String>> declaredPermissions = new LinkedHashMap<>();
    private boolean validApk = false;

    // Signature state
    private Boolean isSignedV2 = null;
    private Boolean isSignedV3 = null;
    private Boolean isSignedV31 = null;
    private final List<APKSigningBlockV2> v2Blocks = new ArrayList<>();
    private List<APKSignerV2> v2SigningData = null;
    private List<APKSignerV3> v3SigningData = null;
    private List<APKSignerV3> v31SigningData = null;

    // File info
    private final Map<String, String> files = new LinkedHashMap<>();
    private final Map<String, Long> filesCrc32 = new LinkedHashMap<>();

    // ZIP
    private ZipFile zipFile;
    private File tempFile;

    /**
     * Open an APK from a file path.
     *
     * @param filename path to the APK file
     */
    public APK(String filename) {
        this(filename, false, false);
    }

    /**
     * Open an APK from a file path with options.
     *
     * @param filename      path to the APK file
     * @param skipAnalysis  skip manifest parsing if true
     * @param testZip       test ZIP integrity if true
     */
    public APK(String filename, boolean skipAnalysis, boolean testZip) {
        this.filename = filename;
        try {
            File f = new File(filename);
            this.rawBytes = readFileBytes(f);
            this.sha256 = computeSha256(this.rawBytes);
            this.zipFile = new ZipFile(f);
        } catch (IOException e) {
            throw new BrokenAPKError("Failed to open APK file: " + filename, e);
        }

        if (testZip) {
            testZipIntegrity();
        }

        if (!skipAnalysis) {
            apkAnalysis();
        }
    }

    /**
     * Open an APK from raw bytes.
     *
     * @param rawBytes the raw APK bytes
     */
    public APK(byte[] rawBytes) {
        this(rawBytes, false, false);
    }

    /**
     * Open an APK from raw bytes with options.
     *
     * @param rawBytes      the raw APK bytes
     * @param skipAnalysis  skip manifest parsing if true
     * @param testZip       test ZIP integrity if true
     */
    public APK(byte[] rawBytes, boolean skipAnalysis, boolean testZip) {
        this.rawBytes = rawBytes;
        this.sha256 = computeSha256(rawBytes);
        this.filename = "raw_apk_sha256:" + this.sha256;

        try {
            this.tempFile = File.createTempFile("jandroguard_", ".apk");
            this.tempFile.deleteOnExit();
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                fos.write(rawBytes);
            }
            this.zipFile = new ZipFile(tempFile);
        } catch (IOException e) {
            throw new BrokenAPKError("Failed to create temp APK file", e);
        }

        if (testZip) {
            testZipIntegrity();
        }

        if (!skipAnalysis) {
            apkAnalysis();
        }
    }

    /**
     * Run analysis on the APK. Parses AndroidManifest.xml and extracts metadata.
     */
    private void apkAnalysis() {
        String manifestName = "AndroidManifest.xml";
        logger.info("Starting analysis on {}", manifestName);

        byte[] manifestData;
        try {
            manifestData = getFile(manifestName);
        } catch (FileNotPresent e) {
            logger.warn("Missing AndroidManifest.xml. Is this an APK file?");
            return;
        }

        AXMLPrinter ap = new AXMLPrinter(manifestData);
        if (!ap.isValid()) {
            logger.error("Error while parsing AndroidManifest.xml - is the file valid?");
            return;
        }

        this.axml.put(manifestName, ap);
        Document doc = ap.getXmlDoc();
        this.xml.put(manifestName, doc);

        if (ap.isPacked()) {
            logger.warn("XML seems to be packed, operations on the AndroidManifest.xml might fail.");
        }

        Element root = doc.getDocumentElement();
        if (root == null) {
            return;
        }

        if (!"manifest".equals(root.getTagName())) {
            logger.error("AndroidManifest.xml does not start with a <manifest> tag!");
            return;
        }

        this.packageName = getAttributeValue("manifest", "package");
        this.androidVersion.put("Code", getAttributeValue("manifest", "versionCode"));
        this.androidVersion.put("Name", getAttributeValue("manifest", "versionName"));

        // Permissions
        for (String perm : getAllAttributeValues("uses-permission", "name")) {
            if (!this.permissions.contains(perm)) {
                this.permissions.add(perm);
            }
        }

        for (Element usesPermTag : findTags("uses-permission")) {
            String name = getValueFromTag(usesPermTag, "name");
            Integer maxSdk = getPermissionMaxSdk(usesPermTag);
            this.usesPermissions.add(new UsesPermission(name, maxSdk));
        }

        // Declared permissions
        for (Element dPermItem : findTags("permission")) {
            String dPermName = getResStringValue(
                    String.valueOf(getValueFromTag(dPermItem, "name")));
            String dPermLabel = getResStringValue(
                    String.valueOf(getValueFromTag(dPermItem, "label")));
            String dPermDescription = getResStringValue(
                    String.valueOf(getValueFromTag(dPermItem, "description")));
            String dPermGroup = getResStringValue(
                    String.valueOf(getValueFromTag(dPermItem, "permissionGroup")));
            String dPermProtection = getResStringValue(
                    String.valueOf(getValueFromTag(dPermItem, "protectionLevel")));

            Map<String, String> details = new LinkedHashMap<>();
            details.put("label", dPermLabel);
            details.put("description", dPermDescription);
            details.put("permissionGroup", dPermGroup);
            details.put("protectionLevel", dPermProtection);
            this.declaredPermissions.put(dPermName, details);
        }

        this.validApk = true;
        logger.info("APK file was successfully validated!");
    }

    // ---- Namespace helpers ----

    private static String ns(String name) {
        return NS_ANDROID + name;
    }

    // ---- Basic getters ----

    public boolean isValidAPK() {
        return validApk;
    }

    public String getFilename() {
        return filename;
    }

    public String getPackage() {
        return packageName;
    }

    public String getAndroidVersionCode() {
        return androidVersion.get("Code");
    }

    public String getAndroidVersionName() {
        return androidVersion.get("Name");
    }

    public byte[] getRaw() {
        return rawBytes;
    }

    public String getSha256() {
        return sha256;
    }

    // ---- File operations ----

    public List<String> getFiles() {
        List<String> names = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        while (entries.hasMoreElements()) {
            names.add(entries.nextElement().getName());
        }
        return names;
    }

    public byte[] getFile(String filename) {
        ZipEntry entry = zipFile.getEntry(filename);
        if (entry == null) {
            throw new FileNotPresent(filename);
        }
        try (InputStream is = zipFile.getInputStream(entry)) {
            return is.readAllBytes();
        } catch (IOException e) {
            throw new BrokenAPKError("Failed to read " + filename + " from APK", e);
        }
    }

    public byte[] getDex() {
        try {
            return getFile("classes.dex");
        } catch (FileNotPresent e) {
            return new byte[0];
        }
    }

    public List<String> getDexNames() {
        List<String> dexNames = new ArrayList<>();
        for (String name : getFiles()) {
            if (DEX_RE.matcher(name).matches()) {
                dexNames.add(name);
            }
        }
        return dexNames;
    }

    public List<byte[]> getAllDex() {
        List<byte[]> result = new ArrayList<>();
        for (String name : getDexNames()) {
            result.add(getFile(name));
        }
        return result;
    }

    public boolean isMultidex() {
        Pattern re = Pattern.compile("^classes(\\d+)?\\.dex$");
        long count = getFiles().stream().filter(f -> re.matcher(f).matches()).count();
        return count > 1;
    }

    public Map<String, Long> getFilesCrc32() {
        if (filesCrc32.isEmpty()) {
            for (String name : getFiles()) {
                computeCrc32(name);
            }
        }
        return Collections.unmodifiableMap(filesCrc32);
    }

    private byte[] computeCrc32(String filename) {
        byte[] buffer = getFile(filename);
        if (!filesCrc32.containsKey(filename)) {
            CRC32 crc = new CRC32();
            crc.update(buffer);
            long calculated = crc.getValue();
            filesCrc32.put(filename, calculated);

            ZipEntry entry = zipFile.getEntry(filename);
            if (entry != null && entry.getCrc() != calculated) {
                logger.error("File '{}' has different CRC32! Declared: {:08x}, Calculated: {:08x}",
                        filename, entry.getCrc(), calculated);
            }
        }
        return buffer;
    }

    // ---- Manifest query helpers ----

    private String formatValue(String value) {
        if (value != null && packageName != null && !packageName.isEmpty()) {
            int vDot = value.indexOf('.');
            if (vDot == 0) {
                value = packageName + value;
            } else if (vDot == -1) {
                value = packageName + "." + value;
            }
        }
        return value;
    }

    public List<String> getAllAttributeValues(String tagName, String attribute) {
        return getAllAttributeValues(tagName, attribute, true);
    }

    public List<String> getAllAttributeValues(String tagName, String attribute, boolean format) {
        List<String> values = new ArrayList<>();
        for (Element tag : findTags(tagName)) {
            String value = tag.getAttribute(ns(attribute));
            if (value.isEmpty()) {
                value = tag.getAttribute(attribute);
            }
            if (!value.isEmpty()) {
                values.add(format ? formatValue(value) : value);
            }
        }
        return values;
    }

    public String getAttributeValue(String tagName, String attribute) {
        return getAttributeValue(tagName, attribute, false, null);
    }

    public String getAttributeValue(String tagName, String attribute, boolean format, String nameFilter) {
        for (String value : getAllAttributeValues(tagName, attribute, format)) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    public String getValueFromTag(Element tag, String attribute) {
        String value = tag.getAttribute(ns(attribute));
        if (value.isEmpty()) {
            value = tag.getAttribute(attribute);
            if (!value.isEmpty()) {
                logger.warn("Found attribute '{}' on tag '{}' without namespace!",
                        attribute, tag.getTagName());
            }
        }
        return value.isEmpty() ? null : value;
    }

    public List<Element> findTags(String tagName) {
        List<Element> result = new ArrayList<>();
        for (Map.Entry<String, Document> entry : xml.entrySet()) {
            Document doc = entry.getValue();
            if (doc == null) continue;

            Element root = doc.getDocumentElement();
            if (root == null) continue;

            if (root.getTagName().equals(tagName)) {
                result.add(root);
            }

            NodeList nodes = root.getElementsByTagName(tagName);
            for (int i = 0; i < nodes.getLength(); i++) {
                result.add((Element) nodes.item(i));
            }

            // Also search with Android namespace prefix
            NodeList nsNodes = root.getElementsByTagName(NS_ANDROID + tagName);
            for (int i = 0; i < nsNodes.getLength(); i++) {
                result.add((Element) nsNodes.item(i));
            }
        }
        return result;
    }

    // ---- Component queries ----

    public Set<String> getMainActivities() {
        Set<String> actionMain = new HashSet<>();
        Set<String> categoryLauncher = new HashSet<>();

        for (Document doc : xml.values()) {
            if (doc == null) continue;
            Element root = doc.getDocumentElement();
            if (root == null) continue;

            List<Element> items = new ArrayList<>();
            addElements(items, root.getElementsByTagName("activity"));
            addElements(items, root.getElementsByTagName("activity-alias"));

            for (Element item : items) {
                String enabled = item.getAttribute(ns("enabled"));
                if ("false".equals(enabled)) continue;

                NodeList actions = item.getElementsByTagName("action");
                for (int i = 0; i < actions.getLength(); i++) {
                    Element action = (Element) actions.item(i);
                    String val = action.getAttribute(ns("name"));
                    if ("android.intent.action.MAIN".equals(val)) {
                        String activity = item.getAttribute(ns("name"));
                        if (activity.isEmpty()) {
                            activity = item.getAttribute("name");
                        }
                        if (!activity.isEmpty()) {
                            actionMain.add(activity);
                        }
                    }
                }

                NodeList categories = item.getElementsByTagName("category");
                for (int i = 0; i < categories.getLength(); i++) {
                    Element category = (Element) categories.item(i);
                    String val = category.getAttribute(ns("name"));
                    if ("android.intent.category.LAUNCHER".equals(val)) {
                        String activity = item.getAttribute(ns("name"));
                        if (activity.isEmpty()) {
                            activity = item.getAttribute("name");
                        }
                        if (!activity.isEmpty()) {
                            categoryLauncher.add(activity);
                        }
                    }
                }
            }
        }

        Set<String> result = new HashSet<>(actionMain);
        result.retainAll(categoryLauncher);
        return result;
    }

    public String getMainActivity() {
        Set<String> activities = getMainActivities();
        if (activities.size() == 1) {
            return formatValue(activities.iterator().next());
        } else if (activities.size() > 1) {
            Set<String> formatted = new TreeSet<>();
            for (String ma : activities) {
                formatted.add(formatValue(ma));
            }
            List<String> allActivities = getActivities();
            List<String> good = new ArrayList<>();
            for (String ma : formatted) {
                if (allActivities.contains(ma)) {
                    good.add(ma);
                }
            }
            Collections.sort(good);
            if (!good.isEmpty()) {
                return good.get(0);
            }
            return new TreeSet<>(formatted).first();
        }
        return null;
    }

    public List<String> getActivities() {
        return getAllAttributeValues("activity", "name");
    }

    public List<String> getServices() {
        return getAllAttributeValues("service", "name");
    }

    public List<String> getReceivers() {
        return getAllAttributeValues("receiver", "name");
    }

    public List<String> getProviders() {
        return getAllAttributeValues("provider", "name");
    }

    public List<String> getPermissions() {
        return Collections.unmodifiableList(permissions);
    }

    public List<UsesPermission> getUsesPermissions() {
        return Collections.unmodifiableList(usesPermissions);
    }

    /**
     * 1:1 port of python {@code get_declared_permissions()} – returns
     * just the list of declared permission names.  See
     * {@link #getDeclaredPermissionsDetails()} for the full
     * {@code {name: [protection, label, ...]}} map (mirrors python
     * {@code get_declared_permissions_details()}).
     */
    public List<String> getDeclaredPermissions() {
        return new ArrayList<>(declaredPermissions.keySet());
    }

    /**
     * 1:1 port of python {@code get_declared_permissions_details()}.
     * Returns the full per-permission metadata map.  Replaces the older
     * {@code getDeclaredPermissions()} signature whose name conflicted
     * with python's list-returning accessor.
     */
    public Map<String, Map<String, String>> getDeclaredPermissionsDetails() {
        return Collections.unmodifiableMap(declaredPermissions);
    }

    public List<String> getLibraries() {
        return getAllAttributeValues("uses-library", "name");
    }

    public List<String> getFeatures() {
        return getAllAttributeValues("uses-feature", "name");
    }

    // ---- SDK version ----

    public String getMinSdkVersion() {
        return getAttributeValue("uses-sdk", "minSdkVersion");
    }

    public String getMaxSdkVersion() {
        return getAttributeValue("uses-sdk", "maxSdkVersion");
    }

    public String getTargetSdkVersion() {
        return getAttributeValue("uses-sdk", "targetSdkVersion");
    }

    public int getEffectiveTargetSdkVersion() {
        String target = getTargetSdkVersion();
        if (target == null || target.isEmpty()) {
            target = getMinSdkVersion();
        }
        try {
            return Integer.parseInt(target);
        } catch (NumberFormatException | NullPointerException e) {
            return 1;
        }
    }

    // ---- Device type checks ----

    public boolean isWearable() {
        return getFeatures().contains("android.hardware.type.watch");
    }

    public boolean isLeanback() {
        return getFeatures().contains("android.software.leanback");
    }

    // ---- App info ----

    public String getAppName() {
        return getAppName(null);
    }

    public String getAppName(String locale) {
        String appName = getAttributeValue("application", "label");
        if (appName == null) {
            Set<String> activities = getMainActivities();
            if (!activities.isEmpty()) {
                String mainActivity = activities.iterator().next();
                // Try to get label from the main activity
                for (Element tag : findTags("activity")) {
                    String name = tag.getAttribute(ns("name"));
                    if (name.isEmpty()) name = tag.getAttribute("name");
                    if (mainActivity.equals(name)) {
                        appName = tag.getAttribute(ns("label"));
                        if (appName.isEmpty()) {
                            appName = tag.getAttribute("label");
                        }
                        break;
                    }
                }
            }
        }

        if (appName == null || appName.isEmpty()) {
            logger.warn("No app name found for the main activity!");
            return "";
        }

        if (appName.startsWith("@")) {
            ARSCParser resParser = getAndroidResources();
            if (resParser == null) {
                return appName;
            }
            // Resolve resource reference
            try {
                String idStr = appName.substring(1);
                if (idStr.contains(":")) {
                    idStr = idStr.substring(idStr.lastIndexOf(':') + 1);
                }
                int resId = Integer.parseInt(idStr, 16);
                List<Map.Entry<ARSCResTableConfig, ARSCResTableEntry>> configs =
                        resParser.getResConfigs(resId);
                if (configs != null && !configs.isEmpty()) {
                    // ARSCResTableEntry.getValue() returns the resource KEY
                    // name (the identifier from the key string pool, e.g.
                    // "app_name") – NOT the resolved data.  getKeyData()
                    // pulls the actual string from the main string pool,
                    // which mirrors python's
                    // `get_resolved_res_configs(res_id, config)[0][1]`
                    // (tuple element [1] = resolved value).
                    appName = configs.get(0).getValue().getKeyData();
                }
            } catch (NumberFormatException e) {
                logger.warn("Failed to parse resource ID: {}", appName);
            }
        }
        return appName;
    }

    // ---- Intent filters ----

    public Map<String, List<Object>> getIntentFilters(String itemType, String name) {
        Map<String, List<Object>> result = new LinkedHashMap<>();
        result.put("action", new ArrayList<>());
        result.put("category", new ArrayList<>());
        result.put("data", new ArrayList<>());

        String[] dataAttrs = {"scheme", "host", "port", "path",
                "pathPattern", "pathPrefix", "mimeType"};

        for (Document doc : xml.values()) {
            if (doc == null) continue;
            Element root = doc.getDocumentElement();
            if (root == null) continue;

            NodeList items = root.getElementsByTagName(itemType);
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                String itemName = formatValue(item.getAttribute(ns("name")));
                if (!name.equals(itemName)) continue;

                NodeList intentFilters = item.getElementsByTagName("intent-filter");
                for (int j = 0; j < intentFilters.getLength(); j++) {
                    Element filter = (Element) intentFilters.item(j);

                    // Actions
                    NodeList actionNodes = filter.getElementsByTagName("action");
                    for (int k = 0; k < actionNodes.getLength(); k++) {
                        String val = ((Element) actionNodes.item(k)).getAttribute(ns("name"));
                        if (!val.isEmpty() && !result.get("action").contains(val)) {
                            result.get("action").add(val);
                        }
                    }

                    // Categories
                    NodeList catNodes = filter.getElementsByTagName("category");
                    for (int k = 0; k < catNodes.getLength(); k++) {
                        String val = ((Element) catNodes.item(k)).getAttribute(ns("name"));
                        if (!val.isEmpty() && !result.get("category").contains(val)) {
                            result.get("category").add(val);
                        }
                    }

                    // Data
                    NodeList dataNodes = filter.getElementsByTagName("data");
                    for (int k = 0; k < dataNodes.getLength(); k++) {
                        Element dataElem = (Element) dataNodes.item(k);
                        Map<String, String> values = new LinkedHashMap<>();
                        for (String attr : dataAttrs) {
                            String val = dataElem.getAttribute(ns(attr));
                            if (!val.isEmpty()) {
                                values.put(attr, val);
                            }
                        }
                        if (!values.isEmpty()) {
                            result.get("data").add(values);
                        }
                    }
                }
            }
        }

        // Remove empty entries
        result.entrySet().removeIf(e -> ((List<?>) e.getValue()).isEmpty());
        return result;
    }

    // ---- Resources ----

    public AXMLPrinter getAndroidManifestAxml() {
        return axml.get("AndroidManifest.xml");
    }

    public Document getAndroidManifestXml() {
        return xml.get("AndroidManifest.xml");
    }

    public ARSCParser getAndroidResources() {
        ARSCParser parser = arsc.get("resources.arsc");
        if (parser != null) return parser;

        try {
            byte[] data = getFile("resources.arsc");
            parser = new ARSCParser(data);
            arsc.put("resources.arsc", parser);
            return parser;
        } catch (FileNotPresent e) {
            return null;
        }
    }

    // ---- Signature detection ----

    public boolean isSigned() {
        return isSignedV1() || isSignedV2() || isSignedV3() || isSignedV31();
    }

    public boolean isSignedV1() {
        return getSignatureName() != null;
    }

    public boolean isSignedV2() {
        if (isSignedV2 == null) {
            parseV2V3Signature();
        }
        return isSignedV2;
    }

    public boolean isSignedV3() {
        if (isSignedV3 == null) {
            parseV2V3Signature();
        }
        return isSignedV3;
    }

    public boolean isSignedV31() {
        if (isSignedV31 == null) {
            parseV2V3Signature();
        }
        return isSignedV31;
    }

    public boolean hasDuplicateApkSignatureIds() {
        return v2Blocks.stream().anyMatch(APKSigningBlockV2::isDuplicateId);
    }

    // ---- V1 signature ----

    public String getSignatureName() {
        List<String> names = getSignatureNames();
        return names.isEmpty() ? null : names.get(0);
    }

    public List<String> getSignatureNames() {
        List<String> signatures = new ArrayList<>();
        List<String> allFiles = getFiles();

        for (String name : allFiles) {
            Matcher m = SIGNATURE_EXPR.matcher(name);
            if (m.find()) {
                String sfFile = name.substring(0, name.lastIndexOf('.')) + ".SF";
                if (allFiles.contains(sfFile)) {
                    signatures.add(name);
                } else {
                    logger.warn("v1 signature file {} missing .SF file - Partial signature!", name);
                }
            }
        }
        return signatures;
    }

    public List<byte[]> getSignatures() {
        List<byte[]> sigDatas = new ArrayList<>();
        for (String name : getFiles()) {
            if (SIGNATURE_EXPR.matcher(name).find()) {
                sigDatas.add(getFile(name));
            }
        }
        return sigDatas;
    }

    public byte[] getSignature() {
        List<byte[]> sigs = getSignatures();
        return sigs.isEmpty() ? null : sigs.get(0);
    }

    // ---- V2/V3/V3.1 signature parsing ----

    public void parseV2V3Signature() {
        byte[] raw = getRaw();
        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);

        Integer sizeCentral = null;
        Integer offsetCentral = null;

        // Search backwards for End of Central Directory record
        int pos = raw.length - 22;
        while (pos > 0) {
            if (raw[pos] == 0x50 && raw[pos + 1] == 0x4b
                    && raw[pos + 2] == 0x05 && raw[pos + 3] == 0x06) {
                buf.position(pos + 4);
                int thisDisk = buf.getShort() & 0xFFFF;
                int diskCentral = buf.getShort() & 0xFFFF;
                int thisEntries = buf.getShort() & 0xFFFF;
                int totalEntries = buf.getShort() & 0xFFFF;
                sizeCentral = buf.getInt();
                offsetCentral = buf.getInt();

                if (thisDisk != 0 || diskCentral != 0) {
                    logger.warn("This is a multi disk ZIP! Attempting to process its signature anyway!");
                }
                break;
            }
            pos--;
        }

        this.isSignedV2 = false;
        this.isSignedV3 = false;
        this.isSignedV31 = false;

        if (offsetCentral == null) {
            return;
        }

        // Verify Central Directory
        buf.position(offsetCentral);
        if (buf.getInt() != 0x02014b50) {
            throw new BrokenAPKError("No Central Dir at specified offset");
        }

        // Check for APK Signing Block magic
        int endOffset = offsetCentral;
        if (endOffset < 24) return;

        buf.position(endOffset - 24);
        long sizeOfBlock = buf.getLong();
        byte[] magic = new byte[16];
        buf.get(magic);

        if (!Arrays.equals(magic, APK_SIG_MAGIC)) {
            return;
        }

        // Go to start of signing block and verify
        long blockStart = endOffset - sizeOfBlock - 8;
        if (blockStart < 0) return;
        buf.position((int) blockStart);
        long sizeOfBlockStart = buf.getLong();
        if (sizeOfBlockStart != sizeOfBlock) {
            throw new BrokenAPKError("Sizes at beginning and end does not match!");
        }

        // Read key-value pairs
        Set<Integer> seenIds = new HashSet<>();
        while (buf.position() < endOffset - 24) {
            long size = buf.getLong();
            int key = buf.getInt();
            byte[] value = new byte[(int) (size - 4)];
            buf.get(value);

            boolean isDuplicate = seenIds.contains(key);
            if (isDuplicate) {
                logger.warn("Duplicate block ID in APK Signing Block: {}", key);
            }
            seenIds.add(key);
            v2Blocks.add(new APKSigningBlockV2(key, isDuplicate, value));
        }

        // Check which versions are present
        for (APKSigningBlockV2 block : v2Blocks) {
            if (block.getId() == APK_SIG_KEY_V2_SIGNATURE) isSignedV2 = true;
            if (block.getId() == APK_SIG_KEY_V3_SIGNATURE) isSignedV3 = true;
            if (block.getId() == APK_SIG_KEY_V31_SIGNATURE) isSignedV31 = true;
        }
    }

    // ---- V2 signing block parsing ----

    public void parseV2SigningBlock() {
        v2SigningData = new ArrayList<>();
        if (!isSignedV2()) return;

        byte[] blockBytes = null;
        for (APKSigningBlockV2 b : v2Blocks) {
            if (b.getId() == APK_SIG_KEY_V2_SIGNATURE) {
                blockBytes = b.getData();
                break;
            }
        }
        if (blockBytes == null) return;

        ByteBuffer block = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN);

        int sizeSequence = block.getInt();
        if (sizeSequence + 4 != blockBytes.length) {
            throw new BrokenAPKError("size of sequence and blocksize does not match");
        }

        while (block.hasRemaining()) {
            int offSigner = block.position();
            int sizeSigner = block.getInt();

            // Signed data
            int lenSignedData = block.getInt();
            byte[] signedDataBytes = new byte[lenSignedData];
            block.get(signedDataBytes);
            ByteBuffer signedData = ByteBuffer.wrap(signedDataBytes).order(ByteOrder.LITTLE_ENDIAN);

            // Digests
            int lenDigests = signedData.getInt();
            byte[] rawDigests = new byte[lenDigests];
            signedData.get(rawDigests);
            List<APKSignerV2.SignatureInfo> digests = parseSignaturesOrDigests(rawDigests);

            // Certs
            List<byte[]> certs = new ArrayList<>();
            int lenCerts = signedData.getInt();
            int startCerts = signedData.position();
            while (signedData.position() < startCerts + lenCerts) {
                int lenCert = signedData.getInt();
                byte[] cert = new byte[lenCert];
                signedData.get(cert);
                certs.add(cert);
            }

            // Additional attributes
            int lenAttr = signedData.getInt();
            byte[] attributes = new byte[lenAttr];
            signedData.get(attributes);

            APKSignedDataV2 signedDataObj = new APKSignedDataV2();
            signedDataObj.setRawBytes(signedDataBytes);
            signedDataObj.setCertificates(certs);
            signedDataObj.setAdditionalAttributes(attributes);

            // Signatures
            int lenSigs = block.getInt();
            byte[] rawSigs = new byte[lenSigs];
            block.get(rawSigs);
            List<APKSignerV2.SignatureInfo> sigs = parseSignaturesOrDigests(rawSigs);

            // Public key
            int lenPubKey = block.getInt();
            byte[] pubKey = new byte[lenPubKey];
            block.get(pubKey);

            APKSignerV2 signer = new APKSignerV2();
            signer.setSignedData(signedDataObj);
            signer.setSignatures(sigs);
            signer.setPublicKey(pubKey);

            v2SigningData.add(signer);
        }
    }

    // ---- V3 signing block parsing ----

    public void parseV3SigningBlock() {
        parseV3SigningBlock(false);
    }

    public void parseV3SigningBlock(boolean v31) {
        if (v31) {
            v31SigningData = new ArrayList<>();
            if (!isSignedV31()) return;
        } else {
            v3SigningData = new ArrayList<>();
            if (!isSignedV3()) return;
        }

        int sigKey = v31 ? APK_SIG_KEY_V31_SIGNATURE : APK_SIG_KEY_V3_SIGNATURE;
        byte[] blockBytes = null;
        for (APKSigningBlockV2 b : v2Blocks) {
            if (b.getId() == sigKey) {
                blockBytes = b.getData();
                break;
            }
        }
        if (blockBytes == null) return;

        ByteBuffer block = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN);

        int sizeSequence = block.getInt();
        if (sizeSequence + 4 != blockBytes.length) {
            throw new BrokenAPKError("size of sequence and blocksize does not match");
        }

        while (block.hasRemaining()) {
            int offSigner = block.position();
            int sizeSigner = block.getInt();

            // Signed data
            int lenSignedData = block.getInt();
            byte[] signedDataBytes = new byte[lenSignedData];
            block.get(signedDataBytes);
            ByteBuffer signedData = ByteBuffer.wrap(signedDataBytes).order(ByteOrder.LITTLE_ENDIAN);

            // Digests
            int lenDigests = signedData.getInt();
            byte[] rawDigests = new byte[lenDigests];
            signedData.get(rawDigests);

            // Certs
            List<byte[]> certs = new ArrayList<>();
            int lenCerts = signedData.getInt();
            int startCerts = signedData.position();
            while (signedData.position() < startCerts + lenCerts) {
                int lenCert = signedData.getInt();
                byte[] cert = new byte[lenCert];
                signedData.get(cert);
                certs.add(cert);
            }

            // SDK versions in signed data
            int signedDataMinSdk = signedData.getInt();
            int signedDataMaxSdk = signedData.getInt();

            // Additional attributes
            int lenAttr = signedData.getInt();
            byte[] attr = new byte[lenAttr];
            signedData.get(attr);

            APKSignedDataV3 signedDataObj = new APKSignedDataV3();
            signedDataObj.setRawBytes(signedDataBytes);
            signedDataObj.setCertificates(certs);
            signedDataObj.setAdditionalAttributes(attr);
            signedDataObj.setMinSDK(signedDataMinSdk);
            signedDataObj.setMaxSDK(signedDataMaxSdk);

            // Signer SDK versions
            int signerMinSdk = block.getInt();
            int signerMaxSdk = block.getInt();

            // Signatures
            int lenSigs = block.getInt();
            byte[] rawSigs = new byte[lenSigs];
            block.get(rawSigs);
            List<APKSignerV2.SignatureInfo> sigs = parseSignaturesOrDigests(rawSigs);

            // Public key
            int lenPubKey = block.getInt();
            byte[] pubKey = new byte[lenPubKey];
            block.get(pubKey);

            APKSignerV3 signer = new APKSignerV3();
            signer.setSignedData(signedDataObj);
            signer.setSignatures(sigs);
            signer.setPublicKey(pubKey);
            signer.setMinSDK(signerMinSdk);
            signer.setMaxSDK(signerMaxSdk);

            if (v31) {
                v31SigningData.add(signer);
            } else {
                v3SigningData.add(signer);
            }
        }
    }

    // ---- Certificate getters ----

    public List<byte[]> getCertificatesDerV2() {
        if (v2SigningData == null) parseV2SigningBlock();
        List<byte[]> certs = new ArrayList<>();
        for (APKSignerV2 signer : v2SigningData) {
            certs.addAll(signer.getSignedData().getCertificates());
        }
        return certs;
    }

    public List<byte[]> getCertificatesDerV3() {
        if (v3SigningData == null) parseV3SigningBlock(false);
        List<byte[]> certs = new ArrayList<>();
        for (APKSignerV3 signer : v3SigningData) {
            certs.addAll(signer.getSignedData().getCertificates());
        }
        return certs;
    }

    public List<byte[]> getCertificatesDerV31() {
        if (v31SigningData == null) parseV3SigningBlock(true);
        List<byte[]> certs = new ArrayList<>();
        for (APKSignerV3 signer : v31SigningData) {
            certs.addAll(signer.getSignedData().getCertificates());
        }
        return certs;
    }

    public List<byte[]> getPublicKeysDerV2() {
        if (v2SigningData == null) parseV2SigningBlock();
        List<byte[]> keys = new ArrayList<>();
        for (APKSignerV2 signer : v2SigningData) {
            keys.add(signer.getPublicKey());
        }
        return keys;
    }

    public List<byte[]> getPublicKeysDerV3() {
        if (v3SigningData == null) parseV3SigningBlock(false);
        List<byte[]> keys = new ArrayList<>();
        for (APKSignerV3 signer : v3SigningData) {
            keys.add(signer.getPublicKey());
        }
        return keys;
    }

    public List<byte[]> getPublicKeysDerV31() {
        if (v31SigningData == null) parseV3SigningBlock(true);
        List<byte[]> keys = new ArrayList<>();
        for (APKSignerV3 signer : v31SigningData) {
            keys.add(signer.getPublicKey());
        }
        return keys;
    }

    // ---- Helper: parse signatures or digests ----

    private List<APKSignerV2.SignatureInfo> parseSignaturesOrDigests(byte[] raw) {
        List<APKSignerV2.SignatureInfo> result = new ArrayList<>();
        if (raw == null || raw.length == 0) return result;

        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int dataLen = buf.getInt();

        while (buf.position() < dataLen + 4) {
            int algorithmId = buf.getInt();
            int digestLen = buf.getInt();
            byte[] digest = new byte[digestLen];
            buf.get(digest);
            result.add(new APKSignerV2.SignatureInfo(algorithmId, digest));
        }
        return result;
    }

    // ---- Private helpers ----

    private String getResStringValue(String value) {
        if (value == null || !value.startsWith("@string/")) {
            return value;
        }
        String key = value.substring(8);
        ARSCParser resParser = getAndroidResources();
        if (resParser == null) return "";

        for (String pkgName : resParser.getPackageNames()) {
            // Try to resolve string resource
            // This is a simplified version; full resolution would need ARSC lookup
        }
        return value;
    }

    private Integer getPermissionMaxSdk(Element item) {
        String maxSdk = getValueFromTag(item, "maxSdkVersion");
        if (maxSdk == null) return null;
        try {
            return Integer.parseInt(maxSdk);
        } catch (NumberFormatException e) {
            logger.warn("{} is not a valid value for <uses-permission> maxSdkVersion", maxSdk);
            return null;
        }
    }

    private void testZipIntegrity() {
        logger.info("Testing zip file integrity, this might take a while...");
        try {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                try (InputStream is = zipFile.getInputStream(entry)) {
                    byte[] buffer = new byte[8192];
                    while (is.read(buffer) != -1) {
                        // Read through to verify
                    }
                }
            }
        } catch (IOException e) {
            throw new BrokenAPKError("The APK is probably broken: zip test returned an error.", e);
        }
    }

    private static byte[] readFileBytes(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            return fis.readAllBytes();
        }
    }

    private static String computeSha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void addElements(List<Element> list, NodeList nodes) {
        for (int i = 0; i < nodes.getLength(); i++) {
            list.add((Element) nodes.item(i));
        }
    }

    /**
     * Close resources. Should be called when done with the APK.
     */
    public void close() {
        try {
            if (zipFile != null) zipFile.close();
        } catch (IOException e) {
            logger.warn("Failed to close zip file", e);
        }
        if (tempFile != null) {
            tempFile.delete();
        }
    }

    /**
     * Holds a uses-permission entry: name + optional maxSdkVersion.
     */
    public static class UsesPermission {
        private final String name;
        private final Integer maxSdkVersion;

        public UsesPermission(String name, Integer maxSdkVersion) {
            this.name = name;
            this.maxSdkVersion = maxSdkVersion;
        }

        public String getName() { return name; }
        public Integer getMaxSdkVersion() { return maxSdkVersion; }

        @Override
        public String toString() {
            if (maxSdkVersion != null) {
                return name + " (maxSdkVersion=" + maxSdkVersion + ")";
            }
            return name;
        }
    }
}
