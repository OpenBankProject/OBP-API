package com.openbankproject.commons.util;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * Finds the methods of a class compiled by Scala 2 that are declared with an
 * empty parameter list, such as {@code def isActive(): Boolean}, as opposed to
 * {@code def isActive: Boolean}. The bytecode of the two is the same; only the
 * Scala signature that scalac 2 stores in the ScalaSignature annotation of a
 * top-level class tells them apart.
 *
 * This reads that signature without scala-reflect. It reads only what it needs:
 * the names, the class symbol, and the method symbols owned by it whose type is
 * a method type with no parameters. A class without a Scala 2 signature (a Java
 * class, a class nested in another, or a class compiled by Scala 3) gives an
 * empty set.
 */
public final class EmptyParenMethods {

    private static final int TERMNAME = 1;
    private static final int TYPENAME = 2;
    private static final int FIRST_SYMBOL_TAG = 3; // NONEsym
    private static final int CLASS_SYMBOL = 6;
    private static final int VAL_SYMBOL = 8;
    private static final int LAST_SYMBOL_REF_TAG = 10; // EXTMODCLASSref
    private static final int METHOD_TYPE = 20;

    private EmptyParenMethods() {
    }

    public static Set<String> of(Class<?> clazz) {
        Set<String> result = new HashSet<>();
        String encoded;
        scala.reflect.ScalaSignature signature = clazz.getAnnotation(scala.reflect.ScalaSignature.class);
        scala.reflect.ScalaLongSignature longSignature = clazz.getAnnotation(scala.reflect.ScalaLongSignature.class);
        if (signature != null) {
            encoded = signature.bytes();
        } else if (longSignature != null) {
            encoded = String.join("", longSignature.bytes()); // a long signature is split into parts
        } else {
            return result;
        }
        byte[] bytes = decode(encoded.getBytes(StandardCharsets.UTF_8));
        Reader header = new Reader(bytes, 0);
        header.nat(); // major version
        header.nat(); // minor version
        int count = header.nat();
        int[] start = new int[count];
        for (int i = 0; i < count; i++) {
            start[i] = header.position;
            header.position++; // tag
            int length = header.nat();
            header.position += length;
        }
        int classIndex = -1;
        for (int i = 0; i < count && classIndex < 0; i++) {
            if (tag(bytes, start, i) == CLASS_SYMBOL && clazz.getSimpleName().equals(name(bytes, start, new Reader(bytes, dataStart(bytes, start, i)).nat()))) {
                classIndex = i;
            }
        }
        if (classIndex < 0) {
            return result;
        }
        for (int i = 0; i < count; i++) {
            if (tag(bytes, start, i) != VAL_SYMBOL) {
                continue;
            }
            Reader reader = new Reader(bytes, dataStart(bytes, start, i));
            int nameRef = reader.nat();
            int ownerRef = reader.nat();
            if (ownerRef != classIndex) {
                continue;
            }
            reader.nat(); // flags
            int infoRef = reader.nat();
            int refTag = tag(bytes, start, infoRef);
            if (refTag >= FIRST_SYMBOL_TAG && refTag <= LAST_SYMBOL_REF_TAG) {
                infoRef = reader.nat(); // the first reference was the private-within symbol
            }
            if (tag(bytes, start, infoRef) == METHOD_TYPE) {
                Reader type = new Reader(bytes, start[infoRef] + 1);
                int length = type.nat();
                int end = type.position + length;
                type.nat(); // the result type
                String name = name(bytes, start, nameRef);
                if (type.position == end && !name.equals("<init>")) { // no parameter symbols follow; not a constructor
                    result.add(name);
                }
            }
        }
        return result;
    }

    private static int tag(byte[] bytes, int[] start, int index) {
        return bytes[start[index]];
    }

    private static int dataStart(byte[] bytes, int[] start, int index) {
        Reader reader = new Reader(bytes, start[index] + 1);
        reader.nat(); // length
        return reader.position;
    }

    private static String name(byte[] bytes, int[] start, int index) {
        int tag = tag(bytes, start, index);
        if (tag != TERMNAME && tag != TYPENAME) {
            return "";
        }
        Reader reader = new Reader(bytes, start[index] + 1);
        int length = reader.nat();
        return new String(bytes, reader.position, length, StandardCharsets.UTF_8);
    }

    private static final class Reader {
        private final byte[] bytes;
        private int position;

        Reader(byte[] bytes, int position) {
            this.bytes = bytes;
            this.position = position;
        }

        // a number written in 7-bit groups, most significant first; a set high bit means more follow
        int nat() {
            long value = 0;
            int b;
            do {
                b = bytes[position++];
                value = (value << 7) + (b & 0x7f);
            } while ((b & 0x80) != 0);
            return (int) value;
        }
    }

    // The signature is stored as 7-bit bytes, each one more than its value, with 0x7f written as 0 (or as 0xc0 0x80).
    private static byte[] decode(byte[] src) {
        int length = 0;
        int i = 0;
        while (i < src.length) {
            int in = src[i] & 0xff;
            if (in == 0xc0 && i + 1 < src.length && (src[i + 1] & 0xff) == 0x80) {
                src[length] = 0x7f;
                i += 2;
            } else if (in == 0) {
                src[length] = 0x7f;
                i += 1;
            } else {
                src[length] = (byte) (in - 1);
                i += 1;
            }
            length++;
        }
        int outLength = (length * 7 + 7) / 8;
        byte[] out = new byte[outLength];
        long buffer = 0;
        int bits = 0;
        int j = 0;
        for (int k = 0; k < length; k++) {
            buffer |= ((long) (src[k] & 0x7f)) << bits;
            bits += 7;
            if (bits >= 8) {
                out[j++] = (byte) (buffer & 0xff);
                buffer >>>= 8;
                bits -= 8;
            }
        }
        if (j < outLength) {
            out[j] = (byte) (buffer & 0xff);
        }
        return out;
    }
}
