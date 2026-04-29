package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Parser for Android resource table files (resources.arsc).
 *
 * The ARSC file is chunk-based, starting with a RES_TABLE_TYPE chunk
 * containing a StringPool and one or more packages.
 *
 * Usage:
 * <pre>
 *   byte[] data = Files.readAllBytes(Path.of("resources.arsc"));
 *   ARSCParser parser = new ARSCParser(data);
 *   for (String pkg : parser.getPackageNames()) {
 *       System.out.println("Package: " + pkg);
 *   }
 * </pre>
 */
public class ARSCParser {

    private static final Logger logger = LoggerFactory.getLogger(ARSCParser.class);

    private final ByteBuffer buf;
    private final int bufSize;
    private boolean analyzed = false;

    private final ARSCHeader header;
    private final int packageCount;
    private StringBlock stringpoolMain;

    // packages[packageName] = list of parsed objects
    private final Map<String, List<Object>> packages = new LinkedHashMap<>();

    // Analyzed data
    private final Map<String, Map<String, Map<String, List<?>>>> values = new LinkedHashMap<>();
    private final Map<Integer, Map<ARSCResTableConfig, ARSCResTableEntry>> resourceValues = new HashMap<>();
    private final Map<String, Map<ARSCResType, Set<ARSCResTableConfig>>> resourceConfigs = new HashMap<>();
    private final Map<String, Map<String, Map<String, Integer>>> resourceKeys = new HashMap<>();

    private Map<String, ?> resolvedStrings;

    public ARSCParser(byte[] rawBuff) {
        this.buf = ByteBuffer.wrap(rawBuff).order(ByteOrder.LITTLE_ENDIAN);
        this.bufSize = rawBuff.length;

        if (bufSize < 8 || bufSize > 0xFFFFFFFFL) {
            throw new ResParserError("Invalid file size " + bufSize + " for resources.arsc");
        }

        // Parse ResTable_header
        this.header = new ARSCHeader(buf, RES_TABLE_TYPE);

        if (header.getHeaderSize() != 12) {
            logger.warn("ResTable_header has unexpected header size! Expected 12, got {}", header.getHeaderSize());
        }
        if (header.getSize() > bufSize) {
            throw new ResParserError(String.format(
                    "File seems truncated. Filesize: %d, declared: %d", bufSize, header.getSize()));
        }
        if (header.getSize() < bufSize) {
            logger.warn("Resource file has data appended. Filesize: {}, declared: {}", bufSize, header.getSize());
        }

        this.packageCount = buf.getInt();
        if (packageCount < 1) {
            logger.warn("Number of packages is less than 1!");
        }

        buf.position(header.getStart() + header.getHeaderSize());

        // Parse top-level chunks
        while (buf.position() <= header.getEnd() - ARSCHeader.SIZE) {
            ARSCHeader resHeader;
            try {
                resHeader = new ARSCHeader(buf);
            } catch (ResParserError e) {
                logger.error("Error parsing chunk header: {}", e.getMessage());
                break;
            }

            if (resHeader.getEnd() > header.getEnd()) {
                logger.warn("Invalid chunk: larger than outer chunk: {}", resHeader);
                break;
            }

            if (resHeader.getType() == RES_STRING_POOL_TYPE) {
                if (stringpoolMain != null) {
                    logger.warn("Already found a main string pool, skipping duplicate");
                } else {
                    stringpoolMain = new StringBlock(buf, resHeader.getHeaderSize(),
                            resHeader.getSize(), resHeader.getStart());
                    logger.debug("Found main string pool: {}", stringpoolMain);
                }
            } else if (resHeader.getType() == RES_TABLE_PACKAGE_TYPE) {
                parsePackage(resHeader);
            } else {
                logger.warn("Unknown chunk type: {}", resHeader);
            }

            buf.position(resHeader.getEnd());
        }
    }

    private void parsePackage(ARSCHeader resHeader) {
        ARSCResTablePackage currentPackage = new ARSCResTablePackage(buf, resHeader);
        String packageName = currentPackage.getName();

        // Parse type string pool
        buf.position(currentPackage.getHeader().getStart() + currentPackage.getTypeStrings());
        ARSCHeader typeSPHeader = new ARSCHeader(buf, RES_STRING_POOL_TYPE);
        StringBlock mTableStrings = new StringBlock(buf, typeSPHeader.getHeaderSize(),
                typeSPHeader.getSize(), typeSPHeader.getStart());

        // Parse key string pool
        buf.position(currentPackage.getHeader().getStart() + currentPackage.getKeyStrings());
        ARSCHeader keySPHeader = new ARSCHeader(buf, RES_STRING_POOL_TYPE);
        StringBlock mKeyStrings = new StringBlock(buf, keySPHeader.getHeaderSize(),
                keySPHeader.getSize(), keySPHeader.getStart());

        List<Object> pkgList = packages.computeIfAbsent(packageName, k -> new ArrayList<>());
        pkgList.add(currentPackage);
        pkgList.add(mTableStrings);
        pkgList.add(mKeyStrings);

        PackageContext pc = new PackageContext(currentPackage, stringpoolMain, mTableStrings, mKeyStrings);

        int nextIdx = resHeader.getStart() + resHeader.getHeaderSize()
                + typeSPHeader.getSize() + keySPHeader.getSize();
        buf.position(nextIdx);

        // Read inner chunks
        while (buf.position() <= resHeader.getEnd() - ARSCHeader.SIZE) {
            ARSCHeader pkgChunkHeader;
            try {
                pkgChunkHeader = new ARSCHeader(buf);
            } catch (ResParserError e) {
                break;
            }

            if (pkgChunkHeader.getStart() + pkgChunkHeader.getSize() > resHeader.getEnd()) {
                break;
            }

            pkgList.add(pkgChunkHeader);

            if (pkgChunkHeader.getType() == RES_TABLE_TYPE_SPEC_TYPE) {
                pkgList.add(new ARSCResTypeSpec(buf, pc));
            } else if (pkgChunkHeader.getType() == RES_TABLE_TYPE_TYPE) {
                parseResType(buf, pkgChunkHeader, currentPackage, pc, packageName, pkgList);
            } else if (pkgChunkHeader.getType() == RES_TABLE_LIBRARY_TYPE) {
                logger.warn("RES_TABLE_LIBRARY_TYPE chunk is not supported");
            } else {
                logger.warn("Unknown chunk type in package: {}", pkgChunkHeader);
            }

            buf.position(pkgChunkHeader.getEnd());
        }
    }

    private void parseResType(ByteBuffer buf, ARSCHeader pkgChunkHeader,
                              ARSCResTablePackage currentPackage, PackageContext pc,
                              String packageName, List<Object> pkgList) {
        int startOfChunk = buf.position() - 8;
        int expectedEndOfChunk = startOfChunk + pkgChunkHeader.getSize();

        ARSCResType aResType = new ARSCResType(buf, pc);
        pkgList.add(aResType);

        resourceConfigs.computeIfAbsent(packageName, k -> new HashMap<>())
                .computeIfAbsent(aResType, k -> new HashSet<>())
                .add(aResType.getConfig());

        // Parse entry offsets
        List<int[]> entries = new ArrayList<>();

        for (int i = 0; i < aResType.getEntryCount(); i++) {
            if ((aResType.getFlags() & FLAG_SPARSE) != 0) {
                int idx = buf.getShort() & 0xFFFF;
                int off = buf.getShort() & 0xFFFF;
                currentPackage.mResId = (currentPackage.mResId & 0xFFFF0000) | idx;
                entries.add(new int[]{off * 4, currentPackage.mResId});
            } else {
                currentPackage.mResId = (currentPackage.mResId & 0xFFFF0000) | i;
                if ((aResType.getFlags() & FLAG_OFFSET16) != 0) {
                    int offset16 = buf.getShort() & 0xFFFF;
                    if (offset16 == NO_ENTRY_16) continue;
                    entries.add(new int[]{offset16 * 4, currentPackage.mResId});
                } else {
                    long offset32 = buf.getInt() & 0xFFFFFFFFL;
                    if (offset32 == NO_ENTRY_32) continue;
                    entries.add(new int[]{(int) offset32, currentPackage.mResId});
                }
            }
        }

        pkgList.add(entries);

        int expectedEntriesStart = startOfChunk + aResType.getEntriesStart();
        int baseOffset = expectedEntriesStart;

        for (int[] entry : entries) {
            int entryOffset = entry[0];
            int resId = entry[1];
            if (entryOffset != -1) {
                ARSCResTableEntry ate = new ARSCResTableEntry(
                        buf, baseOffset + entryOffset, expectedEndOfChunk, resId, pc);
                pkgList.add(ate);

                if (ate.isWeak()) {
                    buf.position(ate.getStart());
                }
            }
        }
    }

    // --- Analysis ---

    private void analyse() {
        if (analyzed) return;
        analyzed = true;

        for (String packageName : packages.keySet()) {
            Map<String, Map<String, List<?>>> pkgValues = new LinkedHashMap<>();
            values.put(packageName, pkgValues);

            List<Object> pkgList = packages.get(packageName);
            int nb = 3;
            while (nb < pkgList.size()) {
                Object item = pkgList.get(nb);
                if (item instanceof ARSCHeader) {
                    ARSCHeader h = (ARSCHeader) item;
                    if (h.getType() == RES_TABLE_TYPE_TYPE) {
                    ARSCResType aResType = (ARSCResType) pkgList.get(nb + 1);
                    String locale = aResType.getConfig().getLanguageAndRegion();

                    Map<String, List<?>> cValue = pkgValues.computeIfAbsent(locale, k -> {
                        Map<String, List<?>> m = new LinkedHashMap<>();
                        m.put("public", new ArrayList<>());
                        return m;
                    });

                    @SuppressWarnings("unchecked")
                    List<int[]> entries = (List<int[]>) pkgList.get(nb + 2);

                    int nbI = 0;
                    for (int[] entry : entries) {
                        if (entry[0] != -1) {
                            ARSCResTableEntry ate = (ARSCResTableEntry) pkgList.get(nb + 3 + nbI);

                            resourceValues.computeIfAbsent(ate.getMResId(), k -> new HashMap<>())
                                    .put(aResType.getConfig(), ate);

                            resourceKeys.computeIfAbsent(packageName, k -> new HashMap<>())
                                    .computeIfAbsent(aResType.getType(), k -> new HashMap<>())
                                    .put(ate.getValue(), ate.getMResId());

                            if (ate.getIndex() != -1) {
                                @SuppressWarnings("unchecked")
                                List<Object[]> publicList = (List<Object[]>) cValue.get("public");
                                publicList.add(new Object[]{aResType.getType(), ate.getValue(), ate.getMResId()});
                            }

                            nbI++;
                        }
                    }
                    nb += 3 + nbI - 1;
                    }
                }
                nb++;
            }
        }
    }

    // --- Public API ---

    public List<String> getPackageNames() {
        return new ArrayList<>(packages.keySet());
    }

    public List<String> getLocales(String packageName) {
        analyse();
        Map<String, Map<String, List<?>>> pkgValues = values.get(packageName);
        return pkgValues != null ? new ArrayList<>(pkgValues.keySet()) : Collections.emptyList();
    }

    public List<String> getTypes(String packageName, String locale) {
        analyse();
        var pkgValues = values.get(packageName);
        if (pkgValues == null) return Collections.emptyList();
        var localeValues = pkgValues.get(locale);
        if (localeValues == null) return Collections.emptyList();
        return new ArrayList<>(localeValues.keySet());
    }

    /**
     * Get resource configurations for a given resource ID.
     */
    public List<Map.Entry<ARSCResTableConfig, ARSCResTableEntry>> getResConfigs(
            int rid, ARSCResTableConfig config, boolean fallback) {
        analyse();

        if (rid == 0) throw new IllegalArgumentException("rid should be set");

        Map<ARSCResTableConfig, ARSCResTableEntry> resOptions = resourceValues.get(rid);
        if (resOptions == null) {
            logger.warn("Resource 0x{} not found", String.format("%08x", rid));
            return Collections.emptyList();
        }

        if (resOptions.size() > 1 && config != null) {
            if (resOptions.containsKey(config)) {
                return List.of(Map.entry(config, resOptions.get(config)));
            } else if (fallback && config.equals(ARSCResTableConfig.defaultConfig())) {
                logger.warn("No default config for rid 0x{}, using fallback", String.format("%08x", rid));
                return List.of(resOptions.entrySet().iterator().next());
            }
            return Collections.emptyList();
        }

        return new ArrayList<>(resOptions.entrySet());
    }

    public List<Map.Entry<ARSCResTableConfig, ARSCResTableEntry>> getResConfigs(int rid) {
        return getResConfigs(rid, null, true);
    }

    /**
     * Get the resource ID for a given package, type, and key name.
     */
    public Integer getResIdByKey(String packageName, String resourceType, String key) {
        analyse();
        var types = resourceKeys.get(packageName);
        if (types == null) return null;
        var keys = types.get(resourceType);
        if (keys == null) return null;
        return keys.get(key);
    }

    /**
     * Parse an ID string like "@[package:]DEADBEEF" into (resId, packageName).
     */
    public static int[] parseId(String name) {
        if (!name.startsWith("@")) {
            throw new IllegalArgumentException("Not a valid resource ID, must start with @: " + name);
        }
        name = name.substring(1);
        String resIdStr;
        if (name.contains(":")) {
            String[] parts = name.split(":", 2);
            resIdStr = parts[1];
        } else {
            resIdStr = name;
        }
        if (resIdStr.length() != 8) {
            throw new IllegalArgumentException("Numerical ID is not 8 characters long: " + resIdStr);
        }
        return new int[]{Integer.parseUnsignedInt(resIdStr, 16)};
    }

    public StringBlock getMainStringPool() { return stringpoolMain; }
    public int getPackageCount() { return packageCount; }
}
