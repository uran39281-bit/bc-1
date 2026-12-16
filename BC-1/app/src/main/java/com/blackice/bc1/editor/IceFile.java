package com.blackice.bc1.editor;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * BLACK ICE portable envelope v1. A random, per-file salt derives the AES key from the
 * sharing passphrase. Each bounded record authenticates the entire header, its length
 * and sequence number. The last record must authenticate an empty payload, followed
 * immediately by EOF. This avoids buffering a multi-gigabyte archive in an AEAD provider.
 */
final class IceFile {
    private static final byte[] MAGIC = {'B','I','C','E',13,10,26,1};
    private static final int SALT = 16, BASE = 8, HEADER = MAGIC.length + SALT + BASE;
    private static final int BLOCK = 256 * 1024, TAG = 16, ITERATIONS = 600_000;
    private IceFile() {}

    /** Peeks at the signature while leaving the buffered source usable for ZIP or ICE. */
    static boolean matches(BufferedInputStream input) throws IOException {
        input.mark(MAGIC.length);
        try {
            for (byte b : MAGIC) if (input.read() != (b & 255)) return false;
            return true;
        } finally { input.reset(); }
    }

    private static SecretKeySpec derive(byte[] header, char[] password) throws IOException {
        if (password == null || password.length == 0) throw new IOException("Enter the project passphrase.");
        byte[] salt = Arrays.copyOfRange(header, MAGIC.length, MAGIC.length + SALT);
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, 256);
        try {
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try { return new SecretKeySpec(key, "AES"); }
            finally { Arrays.fill(key, (byte) 0); }
        } catch (GeneralSecurityException e) {
            throw new IOException("Project encryption is unavailable.", e);
        } finally { spec.clearPassword(); }
    }

    private static byte[] record(int mode, SecretKeySpec key, byte[] header, int index,
                                 byte[] bytes, int length) throws IOException {
        if (index < 0) throw new IOException("Project archive is too large.");
        byte[] nonce = ByteBuffer.allocate(12).put(header, HEADER - BASE, BASE).putInt(index).array();
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(TAG * 8, nonce));
            cipher.updateAAD(header);
            cipher.updateAAD(ByteBuffer.allocate(8).putInt(index).putInt(length).array());
            return cipher.doFinal(bytes, 0, mode == Cipher.ENCRYPT_MODE ? length : length + TAG);
        } catch (GeneralSecurityException e) {
            throw new IOException(mode == Cipher.ENCRYPT_MODE ? "Could not encrypt project."
                    : "Incorrect passphrase or damaged .ice file.", e);
        }
    }

    /** The caller owns the destination and calls finish only after a complete ZIP write. */
    static final class Writer extends OutputStream {
        private final DataOutputStream out;
        private final byte[] header = new byte[HEADER], plain = new byte[BLOCK];
        private final SecretKeySpec key;
        private int count, index;
        private boolean finished;

        Writer(OutputStream destination, char[] password) throws IOException {
            out = new DataOutputStream(destination);
            new SecureRandom().nextBytes(header);
            System.arraycopy(MAGIC, 0, header, 0, MAGIC.length);
            key = derive(header, password);
            out.write(header);
        }

        @Override public void write(int b) throws IOException {
            if (finished) throw new IOException("Archive is closed.");
            plain[count++] = (byte)b;
            if (count == BLOCK) seal();
        }

        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            if (finished) throw new IOException("Archive is closed.");
            while (length > 0) {
                int size = Math.min(BLOCK - count, length);
                System.arraycopy(bytes, offset, plain, count, size);
                count += size;
                offset += size;
                length -= size;
                if (count == BLOCK) seal();
            }
        }

        private void seal() throws IOException {
            byte[] encrypted = record(Cipher.ENCRYPT_MODE, key, header, index++, plain, count);
            out.writeInt(count);
            out.write(encrypted);
            count = 0;
        }

        void finish() throws IOException {
            if (finished) return;
            if (count != 0) seal();
            seal();
            finished = true;
            out.flush();
        }
    }

    static final class Reader extends InputStream {
        private final DataInputStream in;
        private final byte[] header = new byte[HEADER];
        private final SecretKeySpec key;
        private byte[] plain = new byte[0];
        private int offset, index;
        private boolean end;

        Reader(InputStream source, char[] password) throws IOException {
            in = new DataInputStream(source);
            in.readFully(header);
            if (!Arrays.equals(MAGIC, Arrays.copyOf(header, MAGIC.length)))
                throw new IOException("Unsupported BLACK ICE project format.");
            key = derive(header, password);
        }

        private boolean ready() throws IOException {
            if (end) return false;
            if (offset < plain.length) return true;
            try {
                int length = in.readInt();
                if (length < 0 || length > BLOCK) throw new IOException("Invalid .ice record.");
                byte[] sealed = new byte[length + TAG];
                in.readFully(sealed);
                plain = record(Cipher.DECRYPT_MODE, key, header, index++, sealed, length);
                offset = 0;
                if (length != 0) return true;
                if (in.read() != -1) throw new IOException("Unexpected data after .ice project.");
                end = true;
                return false;
            } catch (EOFException e) { throw new IOException("Incomplete .ice file.", e); }
        }

        @Override public int read() throws IOException { return ready() ? plain[offset++] & 255 : -1; }
        @Override public int read(byte[] b, int start, int len) throws IOException {
            if (len == 0) return 0;
            if (!ready()) return -1;
            int n = Math.min(len, plain.length - offset);
            System.arraycopy(plain, offset, b, start, n);
            offset += n;
            return n;
        }

        /** ZIP readers stop at the central directory. Verify any unread records before commit. */
        void verifyEnd() throws IOException {
            while (ready()) offset = plain.length;
        }
    }
}
