package com.jandroguard.core.analysis;

import com.jandroguard.JandroGuard;
import com.jandroguard.core.dex.DEX;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for Analysis class.
 * Ported from AndroGuard test_analysis.py.
 */
@DisplayName("Analysis Tests")
class AnalysisTest {

    private byte[] loadResource(String path) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(is, "Resource not found: " + path);
            return is.readAllBytes();
        }
    }

    @Nested
    @DisplayName("Basic DEX Analysis")
    class BasicDexAnalysis {

        @Test
        @DisplayName("Create Analysis from classes.dex")
        void testDex() throws IOException {
            byte[] data = loadResource("data/APK/classes.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            assertNotNull(dx);
        }

        @Test
        @DisplayName("AnalysisTest.dex - internal/external class counts")
        void testAnalysisTestDex() throws IOException {
            byte[] data = loadResource("data/APK/AnalysisTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            assertEquals(1, dx.getInternalClasses().size());
            assertEquals(4, dx.getInternalMethods().size());
            assertEquals(4, dx.getExternalMethods().size());
            assertEquals(8, dx.getMethods().size());
            assertEquals(21, dx.getStrings().size());
            assertEquals(0, dx.getFields().size());

            // Check expected external classes
            List<String> externalClassNames = dx.getExternalClasses().stream()
                    .map(ClassAnalysis::getName)
                    .collect(Collectors.toList());
            assertTrue(externalClassNames.contains("Ljava/io/PrintStream;"));
            assertTrue(externalClassNames.contains("Ljava/lang/Object;"));
            assertTrue(externalClassNames.contains("Ljava/math/BigDecimal;"));
            assertTrue(externalClassNames.contains("Ljava/math/BigInteger;"));
        }
    }

    @Nested
    @DisplayName("Interface and Extends Analysis")
    class InterfaceExtendsTests {

        @Test
        @DisplayName("Interface detection")
        void testInterfaces() throws IOException {
            byte[] data = loadResource("data/APK/InterfaceCls.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);

            ClassAnalysis cls = dx.getClassAnalysis("LInterfaceCls;");
            assertNotNull(cls, "LInterfaceCls; not found");
            assertTrue(cls.getImplements().contains("Ljavax/net/ssl/X509TrustManager;"));
            assertEquals("LInterfaceCls;", cls.getName());
        }

        @Test
        @DisplayName("Extends detection")
        void testExtends() throws IOException {
            byte[] data = loadResource("data/APK/ExceptionHandling.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            ClassAnalysis cls = dx.getClassAnalysis("LSomeException;");
            assertNotNull(cls, "LSomeException; not found");
            assertEquals("Ljava/lang/Exception;", cls.getExtends());
            assertEquals("LSomeException;", cls.getName());
            assertFalse(cls.isExternal());

            ClassAnalysis exCls = dx.getClassAnalysis("Ljava/lang/Exception;");
            assertNotNull(exCls, "Ljava/lang/Exception; not found");
            assertEquals("Ljava/lang/Object;", exCls.getExtends());
            assertEquals("Ljava/lang/Exception;", exCls.getName());
            assertTrue(exCls.getImplements().isEmpty());
            assertTrue(exCls.isExternal());
        }
    }

    @Nested
    @DisplayName("Multidex Analysis")
    class MultidexTests {

        @Test
        @DisplayName("Multidex - both classes present")
        void testMultidex() throws IOException {
            JandroGuard jg = JandroGuard.fromAPK(
                    Path.of("src/test/resources/data/APK/multidex.apk"));
            Analysis dx = jg.getAnalysis();

            List<String> classNames = dx.getClasses().stream()
                    .map(ClassAnalysis::getName)
                    .collect(Collectors.toList());
            assertTrue(classNames.contains("Lcom/foobar/foo/Foobar;"),
                    "Foobar class should be present");
            assertTrue(classNames.contains("Lcom/blafoo/bar/Blafoo;"),
                    "Blafoo class should be present");
        }
    }

    @Nested
    @DisplayName("Xref Analysis")
    class XrefTests {

        @Test
        @DisplayName("Xrefs are created correctly for classes.dex")
        void testXrefs() throws IOException {
            byte[] data = loadResource("data/APK/classes.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            ClassAnalysis testcls = dx.getClassAnalysis("Ltests/androguard/TestActivity;");
            assertNotNull(testcls);

            // Find onCreate method
            List<MethodAnalysis> onCreateMethods = dx.findMethods(
                    "Ltests/androguard/TestActivity;", "^onCreate$", ".*", ".*");
            assertEquals(1, onCreateMethods.size());

            MethodAnalysis onCreate = onCreateMethods.get(0);
            assertFalse(onCreate.isExternal());
            assertEquals("onCreate", onCreate.getName());
        }

        @Test
        @DisplayName("String xref offsets in AnalysisTest.dex")
        void testXrefOffsets() throws IOException {
            byte[] data = loadResource("data/APK/AnalysisTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);

            assertEquals(21, dx.getStrings().size());

            Map<String, StringAnalysis> stringsMap = dx.getStringsAnalysis();
            StringAnalysis sa = stringsMap.get("Hello world");
            assertNotNull(sa, "StringAnalysis for 'Hello world' not found");
        }
    }

    @Nested
    @DisplayName("Find Methods")
    class FindTests {

        @Test
        @DisplayName("findClasses with regex filter")
        void testFindClasses() throws IOException {
            byte[] data = loadResource("data/APK/AnalysisTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);

            // Find all classes
            List<ClassAnalysis> allClasses = dx.findClasses(".*");
            assertFalse(allClasses.isEmpty());

            // Find internal only
            List<ClassAnalysis> internalOnly = dx.findClasses(".*", true);
            assertTrue(internalOnly.size() <= allClasses.size());
        }

        @Test
        @DisplayName("findStrings with regex")
        void testFindStrings() throws IOException {
            byte[] data = loadResource("data/APK/AnalysisTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);

            List<StringAnalysis> helloStrings = dx.findStrings(".*Hello.*");
            assertFalse(helloStrings.isEmpty(), "Should find strings containing 'Hello'");
        }
    }

    @Nested
    @DisplayName("Multidex External Tests")
    class MultidexExternalTests {

        private byte[] readDexFromApk(String dexName) throws IOException {
            try (InputStream is = getClass().getClassLoader().getResourceAsStream("data/APK/multidex.apk")) {
                assertNotNull(is);
                ZipInputStream zis = new ZipInputStream(is);
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (entry.getName().equals(dexName)) {
                        return zis.readAllBytes();
                    }
                }
            }
            fail("DEX not found in APK: " + dexName);
            return null;
        }

        @Test
        @DisplayName("Single DEX - class external if not in that DEX")
        void testMultiDexExternal_singleDex() throws IOException {
            byte[] c1 = readDexFromApk("classes.dex");
            byte[] c2 = readDexFromApk("classes2.dex");

            DEX d1 = new DEX(c1);
            DEX d2 = new DEX(c2);

            // Only add d1 - Foobar should be internal, Blafoo not present
            Analysis dx1 = new Analysis();
            dx1.add(d1);

            assertTrue(dx1.isClassPresent("Lcom/foobar/foo/Foobar;"));
            assertFalse(dx1.getClassAnalysis("Lcom/foobar/foo/Foobar;").isExternal());
            assertFalse(dx1.isClassPresent("Lcom/blafoo/bar/Blafoo;"));

            // Only add d2 - Blafoo should be internal, Foobar not present
            Analysis dx2 = new Analysis();
            dx2.add(d2);

            assertTrue(dx2.isClassPresent("Lcom/blafoo/bar/Blafoo;"));
            assertFalse(dx2.getClassAnalysis("Lcom/blafoo/bar/Blafoo;").isExternal());
            assertFalse(dx2.isClassPresent("Lcom/foobar/foo/Foobar;"));
        }

        @Test
        @DisplayName("After createXref - referenced class becomes external")
        void testMultiDexExternal_xrefCreatesExternal() throws IOException {
            byte[] c2 = readDexFromApk("classes2.dex");
            DEX d2 = new DEX(c2);

            Analysis dx = new Analysis();
            dx.add(d2);

            // Before xref: Foobar not present
            assertFalse(dx.isClassPresent("Lcom/foobar/foo/Foobar;"));

            // After xref: Foobar appears as external (referenced by Blafoo)
            dx.createXref();
            assertTrue(dx.isClassPresent("Lcom/foobar/foo/Foobar;"));
            assertTrue(dx.getClassAnalysis("Lcom/foobar/foo/Foobar;").isExternal());
        }

        @Test
        @DisplayName("Both DEXes added - both classes internal")
        void testMultiDexExternal_bothDexes() throws IOException {
            byte[] c1 = readDexFromApk("classes.dex");
            byte[] c2 = readDexFromApk("classes2.dex");

            DEX d1 = new DEX(c1);
            DEX d2 = new DEX(c2);

            Analysis dx = new Analysis();
            dx.add(d1);
            dx.add(d2);

            assertTrue(dx.isClassPresent("Lcom/foobar/foo/Foobar;"));
            assertFalse(dx.getClassAnalysis("Lcom/foobar/foo/Foobar;").isExternal());
            assertTrue(dx.isClassPresent("Lcom/blafoo/bar/Blafoo;"));
            assertFalse(dx.getClassAnalysis("Lcom/blafoo/bar/Blafoo;").isExternal());
        }
    }

    @Nested
    @DisplayName("Field Xref Tests")
    class FieldXrefTests {

        @Test
        @DisplayName("Field read/write xrefs with offsets - FieldsTest.dex")
        void testXrefOffsetsFields() throws IOException {
            byte[] data = loadResource("data/APK/FieldsTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            // Verify strings exist
            Map<String, StringAnalysis> strings = dx.getStringsAnalysis();
            assertEquals(20, dx.getStrings().size());
            assertTrue(strings.containsKey("hello world"));
            assertTrue(strings.containsKey("sdf"));
            assertTrue(strings.containsKey("hello mars"));
            assertTrue(strings.containsKey("i am static"));

            // Find 'afield'
            List<FieldAnalysis> afieldList = dx.findFields(".*", "afield", ".*", ".*");
            assertFalse(afieldList.isEmpty(), "afield should exist");
            FieldAnalysis afield = afieldList.get(0);

            // Read xrefs: 2 reads (both from method "foonbar"), at offsets 4 and 40
            Set<FieldAnalysis.FieldXrefEntry> reads = afield.getXrefRead();
            assertEquals(2, reads.size(), "afield should have 2 read xrefs");
            List<Integer> readOffsets = reads.stream()
                    .map(FieldAnalysis.FieldXrefEntry::getOffset)
                    .sorted().collect(Collectors.toList());
            assertEquals(List.of(4, 40), readOffsets);
            // All reads from "foonbar"
            for (FieldAnalysis.FieldXrefEntry entry : reads) {
                assertEquals("foonbar", entry.getMethodObj().getName());
            }

            // Write xrefs: 2 writes, at offsets 10 and 32
            Set<FieldAnalysis.FieldXrefEntry> writes = afield.getXrefWrite();
            assertEquals(2, writes.size(), "afield should have 2 write xrefs");
            List<Integer> writeOffsets = writes.stream()
                    .map(FieldAnalysis.FieldXrefEntry::getOffset)
                    .sorted().collect(Collectors.toList());
            assertEquals(List.of(10, 32), writeOffsets);
            List<String> writeMethodNames = writes.stream()
                    .map(e -> e.getMethodObj().getName())
                    .sorted().collect(Collectors.toList());
            assertEquals(List.of("<init>", "foonbar"), writeMethodNames);

            // Find 'cfield' - static field, written in <clinit>
            List<FieldAnalysis> cfieldList = dx.findFields(".*", "cfield", ".*", ".*");
            assertFalse(cfieldList.isEmpty(), "cfield should exist");
            FieldAnalysis cfield = cfieldList.get(0);

            List<String> cfieldWriteNames = cfield.getXrefWrite().stream()
                    .map(e -> e.getMethodObj().getName())
                    .sorted().collect(Collectors.toList());
            assertEquals(List.of("<clinit>"), cfieldWriteNames);

            List<String> cfieldReadNames = cfield.getXrefRead().stream()
                    .map(e -> e.getMethodObj().getName())
                    .sorted().collect(Collectors.toList());
            assertEquals(List.of("foonbar"), cfieldReadNames);
        }

        @Test
        @DisplayName("String xref offset value is correct")
        void testXrefStringOffset() throws IOException {
            byte[] data = loadResource("data/APK/AnalysisTest.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            StringAnalysis sa = dx.getStringsAnalysis().get("Hello world");
            assertNotNull(sa, "StringAnalysis for 'Hello world' not found");

            Set<StringAnalysis.XrefEntry> xrefs = sa.getXrefFrom();
            assertEquals(1, xrefs.size(), "Should have exactly 1 xref");
            assertEquals(4, xrefs.iterator().next().getOffset(), "Offset should be 4");
        }
    }

    @Nested
    @DisplayName("Xref Detail Tests")
    class XrefDetailTests {

        @Test
        @DisplayName("onCreate xref_to targets are correct")
        void testXrefToTargets() throws IOException {
            byte[] data = loadResource("data/APK/classes.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            ClassAnalysis testcls = dx.getClassAnalysis("Ltests/androguard/TestActivity;");
            assertNotNull(testcls);

            // Find onCreate
            MethodAnalysis onCreate = testcls.getMethods().stream()
                    .filter(m -> m.getName().equals("onCreate"))
                    .findFirst().orElse(null);
            assertNotNull(onCreate, "onCreate should exist");
            assertFalse(onCreate.isExternal());

            // Check xref_to targets (methods called by onCreate)
            List<String> xrefToFullNames = onCreate.getXrefTo().stream()
                    .sorted(Comparator.comparingInt(MethodAnalysis.MethodXref::getOffset))
                    .map(x -> x.getMethodObj().getFullName())
                    .collect(Collectors.toList());
            assertEquals(5, xrefToFullNames.size());
            // External method fullName format: "class name descriptor" (space-separated)
            assertEquals("Landroid/app/Activity; onCreate (Landroid/os/Bundle;)V",
                    xrefToFullNames.get(0));

            // Reverse xref: Activity.onCreate should have xref_from containing our onCreate
            List<MethodAnalysis> activityOnCreate = dx.findMethods(
                    "^Landroid/app/Activity;$", "^onCreate$", ".*", ".*");
            assertEquals(1, activityOnCreate.size());
            assertTrue(activityOnCreate.get(0).isExternal());
            assertTrue(activityOnCreate.get(0).isAndroidApi());
            assertTrue(activityOnCreate.get(0).getXrefFrom().stream()
                    .anyMatch(x -> x.getMethodObj() == onCreate));
        }

        @Test
        @DisplayName("testCalls xref_to targets are correct")
        void testXrefToTestCalls() throws IOException {
            byte[] data = loadResource("data/APK/classes.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            ClassAnalysis testcls = dx.getClassAnalysis("Ltests/androguard/TestActivity;");
            MethodAnalysis testCalls = testcls.getMethods().stream()
                    .filter(m -> m.getName().equals("testCalls"))
                    .findFirst().orElse(null);
            assertNotNull(testCalls);

            List<String> xrefToNames = testCalls.getXrefTo().stream()
                    .sorted(Comparator.comparingInt(MethodAnalysis.MethodXref::getOffset))
                    .map(x -> x.getMethodObj().getFullName())
                    .collect(Collectors.toList());
            assertEquals(4, xrefToNames.size());
            // Internal methods use "->" format, external use space format
            assertEquals("Ltests/androguard/TestActivity;->testCall2(J)V",
                    xrefToNames.get(0));
            assertEquals("Ltests/androguard/TestIfs;->testIF(I)I",
                    xrefToNames.get(1));

            // Internal xref: testCall2 should have xref_from containing testCalls
            List<MethodAnalysis> testCall2 = dx.findMethods(
                    "^Ltests/androguard/TestActivity;$", "^testCall2$", ".*", ".*");
            assertEquals(1, testCall2.size());
            assertFalse(testCall2.get(0).isExternal());
            assertTrue(testCall2.get(0).getXrefFrom().stream()
                    .anyMatch(x -> x.getMethodObj() == testCalls));
        }

        @Test
        @DisplayName("new_instance xref for String class")
        void testXrefNewInstance() throws IOException {
            byte[] data = loadResource("data/APK/classes.dex");
            DEX d = new DEX(data);
            Analysis dx = new Analysis(d);
            dx.createXref();

            ClassAnalysis testcls = dx.getClassAnalysis("Ltests/androguard/TestActivity;");
            MethodAnalysis testString = testcls.getMethods().stream()
                    .filter(m -> m.getName().equals("testString"))
                    .findFirst().orElse(null);
            assertNotNull(testString);
            assertFalse(testString.isExternal());

            ClassAnalysis stringCls = dx.getClassAnalysis("Ljava/lang/String;");
            assertNotNull(stringCls);

            // testString should have new_instance xref to String
            boolean hasNewInstanceToString = testString.getXrefTo().stream()
                    .anyMatch(x -> x.getMethodObj().getFullName().contains("Ljava/lang/String;")
                            && x.getMethodObj().getName().equals("<init>"));
            // Note: new_instance may be tracked differently. Check ClassAnalysis.getXrefNewInstance
            Set<ClassAnalysis.MethodXrefEntry> stringNewInstances = stringCls.getXrefNewInstance();
            boolean found = stringNewInstances.stream()
                    .anyMatch(e -> e.getMethod().getName().equals("testString"));
            assertTrue(found, "String class should have new_instance xref from testString");
        }
    }

    @Nested
    @DisplayName("Permissions Tests")
    class PermissionsTests {

        @Test
        @DisplayName("Get permissions used by TestActivity.apk")
        void testPermissions() throws IOException {
            JandroGuard jg = JandroGuard.fromAPK(
                    Path.of("src/test/resources/data/APK/TestActivity.apk"));
            Analysis dx = jg.getAnalysis();

            List<String> usedPermissions = List.of(
                    "android.permission.BROADCAST_STICKY",
                    "android.permission.ACCESS_NETWORK_STATE"
            );

            // Check that all returned permissions are in the expected list
            List<Map.Entry<MethodAnalysis, List<String>>> perms = dx.getPermissions();
            for (Map.Entry<MethodAnalysis, List<String>> entry : perms) {
                for (String p : entry.getValue()) {
                    assertTrue(usedPermissions.contains(p),
                            "Unexpected permission: " + p);
                }
            }

            // Check permission usage for BROADCAST_STICKY
            List<String> stickyMethodNames = List.of("onMenuItemSelected", "navigateUpTo");
            List<String> stickyMethods = dx.getPermissionUsage("android.permission.BROADCAST_STICKY")
                    .stream().map(MethodAnalysis::getName)
                    .sorted().collect(Collectors.toList());
            assertEquals(stickyMethodNames.stream().sorted().collect(Collectors.toList()),
                    stickyMethods);

            // Check permission usage for ACCESS_NETWORK_STATE
            List<String> networkMethodNames = List.of(
                    "getNetworkInfo", "getActiveNetworkInfo", "isActiveNetworkMetered");
            List<String> networkMethods = dx.getPermissionUsage("android.permission.ACCESS_NETWORK_STATE")
                    .stream().map(MethodAnalysis::getName)
                    .sorted().collect(Collectors.toList());
            assertEquals(networkMethodNames.stream().sorted().collect(Collectors.toList()),
                    networkMethods);
        }
    }
}