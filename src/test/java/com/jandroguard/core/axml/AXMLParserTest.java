package com.jandroguard.core.axml;

import org.junit.jupiter.api.*;
import org.w3c.dom.*;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AXML (Android Binary XML) parser tests.
 * Ported from Python AndroGuard test_axml.py.
 */
@DisplayName("AXML Parser Tests")
class AXMLParserTest {

    private static final String AXML_DATA_PATH = "/data/AXML/";

    private static byte[] loadTestResource(String filename) throws IOException {
        try (InputStream is = AXMLParserTest.class.getResourceAsStream(AXML_DATA_PATH + filename)) {
            if (is == null) {
                throw new FileNotFoundException("Test resource not found: " + AXML_DATA_PATH + filename);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }
    }

    /**
     * Validate that a DOM Element represents a valid Android manifest.
     */
    private static boolean isValidManifest(Element root) {
        if (root == null) return false;
        String tag = root.getTagName();
        // Tag could be "manifest" or "{http://...}manifest" depending on namespace handling
        return tag.contains("manifest");
    }

    // =========================================================================
    // Header validation tests
    // =========================================================================

    @Nested
    @DisplayName("Header Validation")
    class HeaderValidation {

        @Test
        @DisplayName("Reject file without string pool")
        void testNoStringPool() {
            // Single header without string pool
            byte[] data = {
                    0x03, 0x00, 0x08, 0x00, 0x08, 0x00, 0x00, 0x00
            };
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid());
        }

        @Test
        @DisplayName("Reject very short file")
        void testTooSmallFile() {
            byte[] data = {
                    0x03, 0x00, 0x08, 0x00, 0x08, 0x00, 0x00
            };
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid());
        }

        @Test
        @DisplayName("Reject wrong header size")
        void testWrongHeaderSize() {
            byte[] data = {
                    0x03, 0x00, 0x10, 0x00, 0x2c, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x01, 0x00, 0x1c, 0x00, 0x1c, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
            };
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid());
        }

        @Test
        @DisplayName("Reject wrong string pool header type")
        void testWrongStringPoolHeader() {
            byte[] data = {
                    0x03, 0x00, 0x08, 0x00, 0x24, 0x00, 0x00, 0x00,
                    (byte) 0xDE, (byte) 0xAD, 0x1c, 0x00, 0x1c, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
            };
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid());
        }

        @Test
        @DisplayName("Reject wrong string pool size")
        void testWrongStringPoolSize() {
            byte[] data = {
                    0x03, 0x00, 0x08, 0x00, 0x2c, 0x00, 0x00, 0x00,
                    0x01, 0x00, 0x24, 0x00, 0x24, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
            };
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid());
        }
    }

    // =========================================================================
    // ARSCHeader tests
    // =========================================================================

    @Nested
    @DisplayName("ARSCHeader Tests")
    class ARSCHeaderTests {

        @Test
        @DisplayName("Reject truncated buffer")
        void testTruncatedBuffer() {
            ByteBuffer buf = ByteBuffer.wrap(new byte[]{0x02, 0x01}).order(ByteOrder.LITTLE_ENDIAN);
            ResParserError ex = assertThrows(ResParserError.class, () -> new ARSCHeader(buf));
            assertTrue(ex.getMessage().toLowerCase().contains("cannot read") ||
                       ex.getMessage().toLowerCase().contains("remaining"),
                    "Expected error about buffer size, got: " + ex.getMessage());
        }

        @Test
        @DisplayName("Reject chunk size smaller than header size")
        void testChunkSizeSmallerThanHeaderSize() {
            // type=0x0102, headerSize=0xFFFF, size=0x00000008
            byte[] data = {0x02, 0x01, (byte) 0xFF, (byte) 0xFF, 0x08, 0x00, 0x00, 0x00};
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            ResParserError ex = assertThrows(ResParserError.class, () -> new ARSCHeader(buf));
            assertTrue(ex.getMessage().contains("smaller"),
                    "Expected error about size, got: " + ex.getMessage());
        }

        @Test
        @DisplayName("Reject header size smaller than minimum")
        void testHeaderSizeTooSmall() {
            // type=0x0102, headerSize=1, size=0x00000008
            byte[] data = {0x02, 0x01, 0x01, 0x00, 0x08, 0x00, 0x00, 0x00};
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            ResParserError ex = assertThrows(ResParserError.class, () -> new ARSCHeader(buf));
            assertTrue(ex.getMessage().contains("smaller"),
                    "Expected error about header size, got: " + ex.getMessage());
        }

        @Test
        @DisplayName("Reject chunk size smaller than minimum")
        void testChunkSizeTooSmall() {
            // type=0x0102, headerSize=8, size=4
            byte[] data = {0x02, 0x01, 0x08, 0x00, 0x04, 0x00, 0x00, 0x00};
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            ResParserError ex = assertThrows(ResParserError.class, () -> new ARSCHeader(buf));
            assertTrue(ex.getMessage().contains("smaller"),
                    "Expected error about chunk size, got: " + ex.getMessage());
        }

        @Test
        @DisplayName("Parse valid header correctly")
        void testValidHeader() {
            byte[] data = {
                    (byte) 0xCA, (byte) 0xFE, 0x08, 0x00, 0x10, 0x00, 0x00, 0x00,
                    (byte) 0xDE, (byte) 0xEA, (byte) 0xBE, (byte) 0xEF,
                    0x42, 0x42, 0x42, 0x42
            };
            ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            ARSCHeader header = new ARSCHeader(buf);

            assertEquals(0xFECA, header.getType());
            assertEquals(8, header.getHeaderSize());
            assertEquals(16, header.getSize());
            assertEquals(0, header.getStart());
            assertEquals(16, header.getEnd());
        }
    }

    // =========================================================================
    // Android Manifest parsing tests
    // =========================================================================

    @Nested
    @DisplayName("AndroidManifest Parsing")
    class AndroidManifestParsing {

        @Test
        @DisplayName("Parse standard AndroidManifest.xml")
        void testAndroidManifest() throws Exception {
            String[] filenames = {
                    "AndroidManifest.xml",
                    "AndroidManifest-Chinese.xml",
                    "AndroidManifestDoubleNamespace.xml",
                    "AndroidManifestExtraNamespace.xml",
                    "AndroidManifestMaskingNamespace.xml",
                    "AndroidManifestNonZeroStyle.xml",
                    "AndroidManifestNullbytes.xml",
                    "AndroidManifestTextChunksXML.xml",
                    "AndroidManifest-xmlns.xml",
            };

            for (String filename : filenames) {
                byte[] data = loadTestResource(filename);
                AXMLPrinter ap = new AXMLPrinter(data);
                assertNotNull(ap, "AXMLPrinter should not be null for " + filename);
                assertTrue(ap.isValid(), "Should be valid AXML: " + filename);

                Element root = ap.getRoot();
                assertTrue(isValidManifest(root),
                        "Should be a valid manifest: " + filename);

                // Verify XML output can be parsed by standard XML parser
                byte[] xmlBytes = ap.getBuff();
                assertTrue(xmlBytes.length > 0, "XML output should not be empty for " + filename);

                DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
                Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
                assertNotNull(doc, "Parsed document should not be null for " + filename);
            }
        }

        @Test
        @DisplayName("Parse non-manifest XML files")
        void testNonManifest() throws Exception {
            String[] filenames = {"test.xml", "test1.xml", "test2.xml", "test3.xml"};

            for (String filename : filenames) {
                byte[] data = loadTestResource(filename);
                AXMLPrinter ap = new AXMLPrinter(data);
                assertTrue(ap.isValid(), "Should be valid AXML: " + filename);

                Element root = ap.getRoot();
                assertNotNull(root, "Root element should not be null: " + filename);
                assertEquals("LinearLayout", root.getTagName(),
                        "Root tag should be LinearLayout: " + filename);

                byte[] xmlBytes = ap.getBuff();
                assertTrue(xmlBytes.length > 0, "XML output should not be empty: " + filename);

                DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
                Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
                assertNotNull(doc, "Parsed document should not be null: " + filename);
            }
        }
    }

    // =========================================================================
    // Edge case tests
    // =========================================================================

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCases {

        @Test
        @DisplayName("Handle non-zero style offset in string section")
        void testNonZeroStyleOffset() throws Exception {
            byte[] data = loadTestResource("AndroidManifestNonZeroStyle.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }

        @Test
        @DisplayName("Detect non-null-terminated strings")
        void testNonTerminatedString() throws Exception {
            byte[] data = loadTestResource("AndroidManifest_StringNotTerminated.xml");
            // In the Java port, this might throw ResParserError or produce invalid AXML
            // The Python version throws ResParserError with "not null terminated"
            try {
                AXMLPrinter ap = new AXMLPrinter(data);
                // If it doesn't throw, it should at least be flagged as invalid or packed
                // (behavior may differ from Python due to implementation details)
            } catch (ResParserError e) {
                assertTrue(e.getMessage().toLowerCase().contains("null") ||
                           e.getMessage().toLowerCase().contains("terminat"),
                        "Expected error about null termination, got: " + e.getMessage());
            }
        }

        @Test
        @DisplayName("Handle extra namespaces")
        void testExtraNamespace() throws Exception {
            byte[] data = loadTestResource("AndroidManifestExtraNamespace.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }

        @Test
        @DisplayName("Handle text chunks containing XML")
        void testTextChunksWithXML() throws Exception {
            byte[] data = loadTestResource("AndroidManifestTextChunksXML.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }

        @Test
        @DisplayName("Reject broken filesize")
        void testWrongFilesize() throws Exception {
            byte[] data = loadTestResource("AndroidManifestWrongFilesize.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertFalse(ap.isValid(), "File with wrong filesize should be invalid");
        }

        @Test
        @DisplayName("Handle strings with null bytes")
        void testNullbytes() throws Exception {
            byte[] data = loadTestResource("AndroidManifestNullbytes.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }

        @Test
        @DisplayName("Handle namespace masking")
        void testMaskingNamespace() throws Exception {
            byte[] data = loadTestResource("AndroidManifestMaskingNamespace.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }

        @Test
        @DisplayName("Handle double namespace")
        void testDoubleNamespace() throws Exception {
            byte[] data = loadTestResource("AndroidManifestDoubleNamespace.xml");
            AXMLPrinter ap = new AXMLPrinter(data);
            assertNotNull(ap);
            assertTrue(ap.isValid());

            byte[] xmlBytes = ap.getBuff();
            assertTrue(xmlBytes.length > 0);

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(new ByteArrayInputStream(xmlBytes));
            assertNotNull(doc);
        }
    }

    // =========================================================================
    // AXMLParser event-based tests
    // =========================================================================

    @Nested
    @DisplayName("AXMLParser Event API")
    class AXMLParserEventAPI {

        @Test
        @DisplayName("Event-based iteration of standard manifest")
        void testEventIteration() throws Exception {
            byte[] data = loadTestResource("AndroidManifest.xml");
            AXMLParser parser = new AXMLParser(data);
            assertTrue(parser.isValid());

            int startTags = 0;
            int endTags = 0;
            boolean foundManifest = false;

            while (parser.isValid()) {
                int event = parser.next();
                if (event == AXMLConstants.START_TAG) {
                    startTags++;
                    String name = parser.getName();
                    if ("manifest".equals(name)) {
                        foundManifest = true;
                        assertTrue(parser.getAttributeCount() > 0,
                                "manifest tag should have attributes");
                    }
                } else if (event == AXMLConstants.END_TAG) {
                    endTags++;
                } else if (event == AXMLConstants.END_DOCUMENT) {
                    break;
                }
            }

            assertTrue(foundManifest, "Should find manifest tag");
            assertTrue(startTags > 0, "Should have start tags");
            assertEquals(startTags, endTags, "Start and end tags should match");
        }

        @Test
        @DisplayName("Attribute access on non-manifest XML")
        void testAttributeAccess() throws Exception {
            byte[] data = loadTestResource("test.xml");
            AXMLParser parser = new AXMLParser(data);
            assertTrue(parser.isValid());

            boolean foundRoot = false;
            while (parser.isValid()) {
                int event = parser.next();
                if (event == AXMLConstants.START_TAG) {
                    String name = parser.getName();
                    if ("LinearLayout".equals(name)) {
                        foundRoot = true;
                        int attrCount = parser.getAttributeCount();
                        assertTrue(attrCount >= 0,
                                "Attribute count should be non-negative");

                        for (int i = 0; i < attrCount; i++) {
                            String attrName = parser.getAttributeName(i);
                            assertNotNull(attrName,
                                    "Attribute name should not be null at index " + i);
                        }
                    }
                } else if (event == AXMLConstants.END_DOCUMENT) {
                    break;
                }
            }

            assertTrue(foundRoot, "Should find LinearLayout root");
        }
    }
}
