package com.blackice.bc1.editor;

import java.io.*;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class IceFileTest {
    private static final String PASS = "My test project • 123";

    private static byte[] seal(byte[] input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        IceFile.Writer writer = new IceFile.Writer(output, PASS.toCharArray());
        try (ZipOutputStream zip = new ZipOutputStream(writer)) {
            zip.putNextEntry(new ZipEntry("project.json"));
            zip.write(input);
            zip.closeEntry();
        }
        writer.finish();
        return output.toByteArray();
    }

    private static byte[] open(byte[] bytes, String pass) throws IOException {
        BufferedInputStream input = new BufferedInputStream(new ByteArrayInputStream(bytes));
        assertTrue(IceFile.matches(input));
        IceFile.Reader reader = new IceFile.Reader(input, pass.toCharArray());
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        try (ZipInputStream zip = new ZipInputStream(reader)) {
            assertEquals("project.json", zip.getNextEntry().getName());
            byte[] buffer = new byte[3107];
            int n;
            while ((n = zip.read(buffer)) != -1) result.write(buffer, 0, n);
            assertNull(zip.getNextEntry());
            reader.verifyEnd();
        }
        return result.toByteArray();
    }

    @Test public void encryptedZipRoundTripsAcrossRecordBoundaries() throws Exception {
        byte[] content = new byte[710_113];
        new Random(12).nextBytes(content);
        byte[] encrypted = seal(content);
        assertFalse(Arrays.equals(encrypted, seal(content)));
        assertArrayEquals(content, open(encrypted, PASS));
        assertFalse(IceFile.matches(new BufferedInputStream(new ByteArrayInputStream(new byte[]{80,75,3,4}))));
    }

    private static void reject(byte[] bytes, String pass) throws Exception {
        try { open(bytes, pass); fail("Untrusted archive was accepted"); }
        catch (IOException expected) { /* Correct rejection */ }
    }

    @Test public void authenticatesPassphraseContentsAndEndOfArchive() throws Exception {
        byte[] bytes = seal(new byte[]{10,14,2});
        reject(bytes, PASS + "x");
        byte[] corrupt = bytes.clone();
        corrupt[44] ^= 1;
        reject(corrupt, PASS);
        reject(Arrays.copyOf(bytes, bytes.length - 20), PASS);
        reject(Arrays.copyOf(bytes, bytes.length + 1), PASS);
        bytes[bytes.length - 1] ^= 1;
        reject(bytes, PASS);
    }
}
