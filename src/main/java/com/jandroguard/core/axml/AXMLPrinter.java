package com.jandroguard.core.axml;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.*;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

import static com.jandroguard.core.axml.AXMLConstants.*;

/**
 * Converts an AXML (Android binary XML) file into a standard XML DOM Document.
 *
 * Usage:
 * <pre>
 *   AXMLPrinter printer = new AXMLPrinter(rawBytes);
 *   if (printer.isValid()) {
 *       byte[] xml = printer.getXml(true);
 *       System.out.println(new String(xml, "UTF-8"));
 *   }
 * </pre>
 */
public class AXMLPrinter {

    private static final Logger logger = LoggerFactory.getLogger(AXMLPrinter.class);

    private static final Pattern VALID_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]*$");
    private static final Pattern INVALID_CHAR_PATTERN = Pattern.compile("[^a-zA-Z0-9._-]");
    private static final Pattern VALID_XML_CHAR = Pattern.compile(
            "^[\\u0020-\\uD7FF\\u0009\\u000A\\u000D\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}]*$");
    private static final Pattern INVALID_XML_CHAR = Pattern.compile(
            "[^\\u0020-\\uD7FF\\u0009\\u000A\\u000D\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}]");

    private final AXMLParser axml;
    private Document doc;
    private Element root;
    private boolean packerWarning;

    public AXMLPrinter(byte[] rawBuff) {
        logger.debug("AXMLPrinter");

        this.axml = new AXMLParser(rawBuff);
        this.packerWarning = false;

        try {
            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            this.doc = builder.newDocument();
        } catch (Exception e) {
            throw new RuntimeException("Failed to create XML document", e);
        }

        Deque<Element> stack = new ArrayDeque<>();

        while (axml.isValid()) {
            int type = axml.next();

            if (type == START_TAG) {
                String name = axml.getName();
                if (name == null || name.isEmpty()) {
                    logger.debug("Empty tag name, skipping");
                    continue;
                }

                String ns = axml.getNamespace();
                String prefix = findPrefix(ns);
                String[] fixed = fixName(prefix, name);
                prefix = fixed[0];
                name = fixed[1];
                String tag = prefix.isEmpty() ? name : prefix + ":" + name;

                Element elem = doc.createElement(tag);

                // Set namespace attributes
                Map<String, String> nsmap = axml.getNsMap();
                for (Map.Entry<String, String> entry : nsmap.entrySet()) {
                    elem.setAttribute("xmlns:" + entry.getKey(), entry.getValue());
                }

                // Set attributes
                for (int i = 0; i < axml.getAttributeCount(); i++) {
                    String attrPrefix = findPrefix(axml.getAttributeNamespace(i));
                    String attrName = axml.getAttributeName(i);
                    String[] fixedAttr = fixName(attrPrefix, attrName);
                    attrPrefix = fixedAttr[0];
                    attrName = fixedAttr[1];

                    String value = fixValue(getAttributeValue(i));
                    String fullName = attrPrefix.isEmpty() ? attrName : attrPrefix + ":" + attrName;

                    if (elem.hasAttribute(fullName)) {
                        logger.warn("Duplicate attribute '{}'! Overwriting.", fullName);
                    }
                    elem.setAttribute(fullName, value);
                }

                if (root == null) {
                    root = elem;
                    doc.appendChild(elem);
                } else {
                    if (stack.isEmpty()) {
                        logger.error("No elements available to attach to! Malformed XML?");
                        break;
                    }
                    stack.peek().appendChild(elem);
                }
                stack.push(elem);
            }

            if (type == END_TAG) {
                if (stack.isEmpty()) {
                    logger.warn("Too many END_TAG! No elements left.");
                } else {
                    String name = axml.getName();
                    if (name == null || name.isEmpty()) {
                        logger.debug("Empty tag name at END_TAG, skipping");
                        continue;
                    }
                    stack.pop();
                }
            }

            if (type == TEXT) {
                if (!stack.isEmpty()) {
                    stack.peek().setTextContent(axml.getText());
                }
            }

            if (type == END_DOCUMENT) {
                if (!axml.getNsMap().isEmpty()) {
                    logger.warn("Not all namespace mappings were closed! Malformed AXML?");
                }
                break;
            }
        }
    }

    /**
     * Get the raw XML without prettification.
     */
    public byte[] getBuff() {
        return getXml(false);
    }

    /**
     * Get the XML as UTF-8 bytes.
     */
    public byte[] getXml(boolean pretty) {
        if (root == null) return new byte[0];

        try {
            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
            if (pretty) {
                transformer.setOutputProperty(OutputKeys.INDENT, "yes");
                transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(doc), new StreamResult(baos));
            return baos.toByteArray();
        } catch (TransformerException e) {
            logger.error("Failed to serialize XML: {}", e.getMessage());
            return new byte[0];
        }
    }

    /**
     * Get the XML as a DOM Document.
     */
    public Document getXmlDoc() {
        return doc;
    }

    /**
     * Get the root element.
     */
    public Element getRoot() {
        return root;
    }

    public boolean isValid() {
        return axml.isValid();
    }

    public boolean isPacked() {
        return packerWarning || axml.isPackerWarning();
    }

    private String getAttributeValue(int index) {
        int valueType = axml.getAttributeValueType(index);
        int valueData = axml.getAttributeValueData(index);
        return ValueFormatter.formatValue(valueType, valueData,
                i -> axml.getAttributeValue(index));
    }

    private String findPrefix(String uri) {
        if (uri == null || uri.isEmpty()) return "";
        Map<String, String> nsmap = axml.getNsMap();
        for (Map.Entry<String, String> entry : nsmap.entrySet()) {
            if (uri.equals(entry.getValue())) {
                return entry.getKey();
            }
        }
        return "";
    }

    private String[] fixName(String prefix, String name) {
        if (!name.isEmpty() && !Character.isLetter(name.charAt(0)) && name.charAt(0) != '_') {
            logger.warn("Invalid start for name '{}'. XML name must start with a letter.", name);
            packerWarning = true;
            name = "_" + name;
        }

        if (name.startsWith("android:") && prefix.isEmpty()) {
            Map<String, String> nsmap = axml.getNsMap();
            if (nsmap.containsKey("android")) {
                prefix = "android";
                name = name.substring("android:".length());
                packerWarning = true;
            }
        } else if (name.contains(":") && prefix.isEmpty()) {
            packerWarning = true;
            int colonIdx = name.indexOf(':');
            String embeddedPrefix = name.substring(0, colonIdx);
            Map<String, String> nsmap = axml.getNsMap();
            if (nsmap.containsKey(embeddedPrefix)) {
                prefix = embeddedPrefix;
                name = name.substring(colonIdx + 1);
            }
        }

        if (!VALID_NAME_PATTERN.matcher(name).matches()) {
            logger.warn("Name '{}' contains invalid characters!", name);
            packerWarning = true;
            name = INVALID_CHAR_PATTERN.matcher(name).replaceAll("_");
        }

        return new String[]{prefix, name};
    }

    private String fixValue(String value) {
        if (value == null) return "";

        // Truncate at null byte
        int nullIdx = value.indexOf('\0');
        if (nullIdx >= 0) {
            packerWarning = true;
            logger.warn("Null byte found in attribute value at position {}", nullIdx);
            value = value.substring(0, nullIdx);
        }

        if (!VALID_XML_CHAR.matcher(value).matches()) {
            logger.warn("Invalid character in value found. Replacing with '_'.");
            packerWarning = true;
            value = INVALID_XML_CHAR.matcher(value).replaceAll("_");
        }

        return value;
    }

    private String printNamespace(String uri) {
        if (uri != null && !uri.isEmpty()) {
            return "{" + uri + "}";
        }
        return "";
    }
}
