package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Parser for Android Binary XML (AXML) files.
 *
 * Parses the binary XML format used in AndroidManifest.xml and other
 * compiled XML resources inside APK files.
 *
 * Usage:
 * <pre>
 *   byte[] data = Files.readAllBytes(Path.of("AndroidManifest.xml"));
 *   AXMLParser parser = new AXMLParser(data);
 *   while (parser.isValid()) {
 *       int event = parser.next();
 *       if (event == AXMLConstants.START_TAG) {
 *           System.out.println("Tag: " + parser.getName());
 *       }
 *       if (event == AXMLConstants.END_DOCUMENT) break;
 *   }
 * </pre>
 */
public class AXMLParser {

    private static final Logger logger = LoggerFactory.getLogger(AXMLParser.class);

    private final ByteBuffer buf;
    private final int bufSize;
    private boolean valid;
    private boolean axmlTampered;
    private boolean packerWarning;
    private int filesize;

    // String pool
    private StringBlock sb;

    // Resource ID mappings
    private final List<Integer> resourceIDs = new ArrayList<>();

    // Namespace mappings (prefix index, uri index)
    private final List<int[]> namespaces = new ArrayList<>();

    // Current parser state
    private int mEvent = -1;
    private int mLineNumber = -1;
    private int mName = -1;
    private int mNamespaceUri = -1;
    private int mCommentIndex = -1;
    private final List<Integer> mAttributes = new ArrayList<>();
    private int mAttributeCount;
    private int mIdAttribute = -1;
    private int mClassAttribute = -1;
    private int mStyleAttribute = -1;

    public AXMLParser(byte[] rawBuff) {
        logger.debug("AXMLParser");
        this.buf = ByteBuffer.wrap(rawBuff).order(ByteOrder.LITTLE_ENDIAN);
        this.bufSize = rawBuff.length;
        this.valid = true;
        this.axmlTampered = false;
        this.packerWarning = false;

        reset();

        if (bufSize < 8) {
            logger.error("Filesize is too small to be a valid AXML file! Filesize: {}", bufSize);
            valid = false;
            return;
        }
        if (bufSize > 0xFFFFFFFFL) {
            logger.error("Filesize is too large to be a valid AXML file! Filesize: {}", bufSize);
            valid = false;
            return;
        }

        ARSCHeader axmlHeader;
        try {
            axmlHeader = new ARSCHeader(buf);
        } catch (ResParserError e) {
            logger.error("Error parsing first resource header: {}", e.getMessage());
            valid = false;
            return;
        }

        this.filesize = axmlHeader.getSize();

        if (axmlHeader.getHeaderSize() == 28024) {
            logger.warn("Header size is 28024! Are you trying to parse a plain XML file?");
        }

        if (axmlHeader.getHeaderSize() != 8) {
            logger.error("Header size does not equal 8! header size = {}", axmlHeader.getHeaderSize());
            valid = false;
            return;
        }

        if (filesize > bufSize) {
            logger.error("Declared filesize does not match real size: {} vs {}", filesize, bufSize);
            valid = false;
            return;
        }

        if (filesize < bufSize) {
            axmlTampered = true;
            logger.warn("Declared filesize ({}) is smaller than total file size ({}). Trying to parse anyways.",
                    filesize, bufSize);
        }

        if (axmlHeader.getType() != RES_XML_TYPE) {
            axmlTampered = true;
            logger.warn("AXML file has an unusual resource type! Resource Type: 0x{}",
                    String.format("%04x", axmlHeader.getType()));
        }

        // Parse the STRING POOL
        ARSCHeader stringHeader;
        try {
            stringHeader = new ARSCHeader(buf, RES_STRING_POOL_TYPE);
        } catch (ResParserError e) {
            logger.error("Error parsing string pool header: {}", e.getMessage());
            valid = false;
            return;
        }

        if (stringHeader.getHeaderSize() != 0x1C) {
            logger.error("String chunk header size does not equal 28! header size = {}", stringHeader.getHeaderSize());
            valid = false;
            return;
        }

        this.sb = new StringBlock(buf, stringHeader.getHeaderSize(), stringHeader.getSize(), stringHeader.getStart());

        buf.position(axmlHeader.getHeaderSize() + stringHeader.getSize());
    }

    public boolean isValid() { return valid; }
    public boolean isAxmlTampered() { return axmlTampered; }
    public boolean isPackerWarning() { return packerWarning; }

    private void reset() {
        mEvent = -1;
        mLineNumber = -1;
        mName = -1;
        mNamespaceUri = -1;
        mAttributes.clear();
        mIdAttribute = -1;
        mClassAttribute = -1;
        mStyleAttribute = -1;
    }

    /**
     * Advance to the next event.
     * @return the event type (START_TAG, END_TAG, TEXT, END_DOCUMENT, etc.)
     */
    public int next() {
        doNext();
        return mEvent;
    }

    private void doNext() {
        if (mEvent == END_DOCUMENT) return;

        reset();

        while (valid) {
            if (buf.position() >= filesize) {
                mEvent = END_DOCUMENT;
                break;
            }

            ARSCHeader h;
            try {
                h = new ARSCHeader(buf);
            } catch (ResParserError e) {
                logger.error("Error parsing resource header: {}", e.getMessage());
                valid = false;
                return;
            }

            // Resource Map chunk
            if (h.getType() == RES_XML_RESOURCE_MAP_TYPE) {
                logger.debug("AXML contains a RESOURCE MAP");
                if (h.getSize() < 8 || (h.getSize() % 4) != 0) {
                    logger.error("Invalid chunk size in XML_RESOURCE_MAP");
                    valid = false;
                    return;
                }
                int count = (h.getSize() - h.getHeaderSize()) / 4;
                for (int i = 0; i < count; i++) {
                    resourceIDs.add(buf.getInt());
                }
                continue;
            }

            // Skip unknown chunk types
            if (h.getType() < RES_XML_FIRST_CHUNK_TYPE || h.getType() > RES_XML_LAST_CHUNK_TYPE) {
                logger.error("Not a XML resource chunk type: 0x{}. Skipping {} bytes",
                        String.format("%04x", h.getType()), h.getSize());
                buf.position(h.getEnd());
                continue;
            }

            // Check header size for XML chunks
            if (h.getHeaderSize() != 0x10) {
                logger.error("XML chunk header size does not match 16! type=0x{}, headerSize=0x{}, size=0x{}",
                        String.format("%04x", h.getType()),
                        String.format("%04x", h.getHeaderSize()),
                        String.format("%04x", h.getSize()));
                buf.position(h.getEnd());
                continue;
            }

            // Line number
            mLineNumber = buf.getInt();
            // Comment index
            mCommentIndex = buf.getInt();

            // START_NAMESPACE
            if (h.getType() == RES_XML_START_NAMESPACE_TYPE) {
                int prefix = buf.getInt();
                int uri = buf.getInt();
                namespaces.add(new int[]{prefix, uri});
                continue;
            }

            // END_NAMESPACE
            if (h.getType() == RES_XML_END_NAMESPACE_TYPE) {
                int prefix = buf.getInt();
                int uri = buf.getInt();
                namespaces.removeIf(ns -> ns[0] == prefix && ns[1] == uri);
                continue;
            }

            // START_TAG
            if (h.getType() == RES_XML_START_ELEMENT_TYPE) {
                mNamespaceUri = buf.getInt();
                mName = buf.getInt();
                /* atStart */ buf.getShort();
                /* atSize */ int atSize = buf.getShort() & 0xFFFF;
                int attributeCount = buf.getInt();
                int classAttribute = buf.getInt();

                mIdAttribute = ((attributeCount >> 16) & 0xFFFF) - 1;
                mAttributeCount = attributeCount & 0xFFFF;
                mStyleAttribute = ((classAttribute >> 16) & 0xFFFF) - 1;
                mClassAttribute = (classAttribute & 0xFFFF) - 1;

                mAttributes.clear();
                for (int i = 0; i < mAttributeCount; i++) {
                    for (int j = 0; j < ATTRIBUTE_LENGTH; j++) {
                        mAttributes.add(buf.getInt());
                    }
                    if (atSize != 20) {
                        // Skip extra attribute data
                        byte[] skip = new byte[atSize - 20];
                        buf.get(skip);
                    }
                }

                // Fix value types: shift right by 24
                for (int i = ATTRIBUTE_IX_VALUE_TYPE; i < mAttributes.size(); i += ATTRIBUTE_LENGTH) {
                    mAttributes.set(i, mAttributes.get(i) >>> 24);
                }

                mEvent = START_TAG;
                break;
            }

            // END_TAG
            if (h.getType() == RES_XML_END_ELEMENT_TYPE) {
                mNamespaceUri = buf.getInt();
                mName = buf.getInt();
                mEvent = END_TAG;
                break;
            }

            // CDATA / TEXT
            if (h.getType() == RES_XML_CDATA_TYPE) {
                mName = buf.getInt();
                // Skip Res_value (size, res0, dataType, data)
                buf.getShort(); // size
                buf.get();      // res0
                buf.get();      // dataType
                buf.getInt();   // data
                mEvent = TEXT;
                break;
            }

            // Unknown XML chunk - skip
            logger.warn("Unknown XML Chunk: 0x{}, skipping {} bytes",
                    String.format("%04x", h.getType()), h.getSize());
            buf.position(h.getEnd());
        }
    }

    // --- Property accessors ---

    public String getName() {
        if (mName == -1 || (mEvent != START_TAG && mEvent != END_TAG)) {
            return "";
        }
        return sb.getString(mName);
    }

    public String getComment() {
        if (mCommentIndex == -1 || mCommentIndex == 0xFFFFFFFF) {
            return null;
        }
        return sb.getString(mCommentIndex);
    }

    public String getNamespace() {
        if (mName == -1 || (mEvent != START_TAG && mEvent != END_TAG)) {
            return "";
        }
        if (mNamespaceUri == -1 || mNamespaceUri == 0xFFFFFFFF) {
            return "";
        }
        return sb.getString(mNamespaceUri);
    }

    public String getText() {
        if (mName == -1 || mEvent != TEXT) {
            return "";
        }
        return sb.getString(mName);
    }

    public int getLineNumber() { return mLineNumber; }

    /**
     * Get the current namespace mapping as {prefix: uri}.
     */
    public Map<String, String> getNsMap() {
        Map<String, String> nsmap = new LinkedHashMap<>();
        Set<Long> seen = new HashSet<>();
        for (int[] ns : namespaces) {
            long key = ((long) ns[0] << 32) | (ns[1] & 0xFFFFFFFFL);
            if (seen.add(key)) {
                String prefix = sb.getString(ns[0]);
                String uri = sb.getString(ns[1]);
                if (!prefix.isEmpty() && !uri.isEmpty()) {
                    nsmap.put(prefix, uri.trim());
                }
            }
        }
        return nsmap;
    }

    // --- Attribute access ---

    public int getAttributeCount() {
        return mEvent == START_TAG ? mAttributeCount : -1;
    }

    private int getAttributeOffset(int index) {
        return index * ATTRIBUTE_LENGTH;
    }

    public int getAttributeUri(int index) {
        int offset = getAttributeOffset(index);
        return mAttributes.get(offset + ATTRIBUTE_IX_NAMESPACE_URI);
    }

    public String getAttributeNamespace(int index) {
        int uri = getAttributeUri(index);
        if (uri == 0xFFFFFFFF || uri == -1) return "";
        return sb.getString(uri);
    }

    public String getAttributeName(int index) {
        int offset = getAttributeOffset(index);
        int name = mAttributes.get(offset + ATTRIBUTE_IX_NAME);
        String res = sb.getString(name);

        // If null string, try resource ID lookup
        if (name < resourceIDs.size()) {
            int attr = resourceIDs.get(name);
            // TODO: look up in SYSTEM_RESOURCES when available
        }

        if (res == null || res.isEmpty()) {
            if (name < resourceIDs.size()) {
                res = String.format("android:UNKNOWN_SYSTEM_ATTRIBUTE_%08x", resourceIDs.get(name));
            } else {
                res = String.format("android:UNKNOWN_SYSTEM_ATTRIBUTE_%08x", name);
            }
        }

        return res;
    }

    public int getAttributeValueType(int index) {
        int offset = getAttributeOffset(index);
        return mAttributes.get(offset + ATTRIBUTE_IX_VALUE_TYPE);
    }

    public int getAttributeValueData(int index) {
        int offset = getAttributeOffset(index);
        return mAttributes.get(offset + ATTRIBUTE_IX_VALUE_DATA);
    }

    public String getAttributeValue(int index) {
        int offset = getAttributeOffset(index);
        int valueType = mAttributes.get(offset + ATTRIBUTE_IX_VALUE_TYPE);
        if (valueType == TYPE_STRING) {
            int valueString = mAttributes.get(offset + ATTRIBUTE_IX_VALUE_STRING);
            return sb.getString(valueString);
        }
        return "";
    }

    /**
     * Get the underlying StringBlock.
     */
    public StringBlock getStringBlock() { return sb; }

    /**
     * Get the resource ID list.
     */
    public List<Integer> getResourceIDs() { return Collections.unmodifiableList(resourceIDs); }
}
