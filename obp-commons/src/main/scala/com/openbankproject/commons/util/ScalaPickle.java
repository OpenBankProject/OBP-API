package com.openbankproject.commons.util;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads what Java reflection cannot see in a class compiled by Scala 2, from
 * the Scala signature that scalac 2 stores in the ScalaSignature annotation of
 * a top-level class (for an object, of its companion class):
 * <ul>
 * <li>the methods declared with an empty parameter list, such as
 * {@code def isActive(): Boolean}, as opposed to {@code def isActive: Boolean}.
 * The bytecode of the two is the same.</li>
 * <li>the members that are not public in Scala: private, protected or private
 * to a package. scalac makes many of them public in the bytecode, for example
 * every protected method of a trait.</li>
 * <li>the members the class declares itself, as opposed to those its traits
 * add to the bytecode of the class.</li>
 * </ul>
 * It reads only what it needs: the names, the class symbol, and the symbols
 * owned by it. A class without a Scala 2 signature (a Java class, a class
 * nested in another, or a class compiled by Scala 3) gives an empty set.
 */
public final class ScalaPickle {

    private static final int TERMNAME = 1;
    private static final int TYPENAME = 2;
    private static final int FIRST_SYMBOL_TAG = 3; // NONEsym
    private static final int CLASS_SYMBOL = 6;
    private static final int VAL_SYMBOL = 8;
    private static final int LAST_SYMBOL_REF_TAG = 10; // EXTMODCLASSref
    private static final int METHOD_TYPE = 20;

    // flags as the pickle stores them
    private static final long PRIVATE = 1L << 2;
    private static final long PROTECTED = 1L << 3;
    private static final long MODULE = 1L << 10;

    private ScalaPickle() {
    }

    /** The methods of the class declared with an empty parameter list. */
    public static Set<String> emptyParenMethods(Class<?> clazz) {
        Set<String> result = new HashSet<>();
        Pickle pickle = Pickle.of(clazz);
        if (pickle == null) {
            return result;
        }
        for (Member member : pickle.members()) {
            if (pickle.tag(member.infoRef) == METHOD_TYPE) {
                Reader type = new Reader(pickle.bytes, pickle.start[member.infoRef] + 1);
                int length = type.nat();
                int end = type.position + length;
                type.nat(); // the result type
                if (type.position == end && !member.name.equals("<init>")) { // no parameter symbols follow; not a constructor
                    result.add(member.name);
                }
            }
        }
        return result;
    }

    /**
     * The names of the members the class declares itself, so without the members it gets from its traits, or null when
     * the class has no Scala signature.
     */
    public static Set<String> declaredMembers(Class<?> clazz) {
        Pickle pickle = Pickle.of(clazz);
        if (pickle == null) {
            return null;
        }
        Set<String> result = new HashSet<>();
        for (Member member : pickle.members()) {
            result.add(member.name);
        }
        return result;
    }

    /** The names of the members of the class that are private, protected or private to a package or class. */
    public static Set<String> nonPublicMembers(Class<?> clazz) {
        Set<String> result = new HashSet<>();
        Pickle pickle = Pickle.of(clazz);
        if (pickle == null) {
            return result;
        }
        for (Member member : pickle.members()) {
            // The field of a val is always private; the access of the val is on its getter.
            if (!member.isField && ((member.flags & (PRIVATE | PROTECTED)) != 0 || member.hasPrivateWithin)) {
                result.add(member.name);
            }
        }
        return result;
    }

    private static final class Member {
        final String name;
        final boolean isField;
        final long flags;
        final boolean hasPrivateWithin;
        final int infoRef;

        Member(String name, boolean isField, long flags, boolean hasPrivateWithin, int infoRef) {
            this.name = name;
            this.isField = isField;
            this.flags = flags;
            this.hasPrivateWithin = hasPrivateWithin;
            this.infoRef = infoRef;
        }
    }

    private static final class Pickle {
        final byte[] bytes;
        final int[] start;
        final int classIndex;

        private Pickle(byte[] bytes, int[] start, int classIndex) {
            this.bytes = bytes;
            this.start = start;
            this.classIndex = classIndex;
        }

        // The signature of an object is on its companion class, the class named without the final $.
        static Pickle of(Class<?> clazz) {
            boolean isObject = clazz.getName().endsWith("$");
            Class<?> holder = clazz;
            if (isObject) {
                try {
                    holder = Class.forName(clazz.getName().substring(0, clazz.getName().length() - 1), false, clazz.getClassLoader());
                } catch (ClassNotFoundException e) {
                    return null;
                }
            }
            String encoded;
            scala.reflect.ScalaSignature signature = holder.getAnnotation(scala.reflect.ScalaSignature.class);
            scala.reflect.ScalaLongSignature longSignature = holder.getAnnotation(scala.reflect.ScalaLongSignature.class);
            if (signature != null) {
                encoded = signature.bytes();
            } else if (longSignature != null) {
                encoded = String.join("", longSignature.bytes()); // a long signature is split into parts
            } else {
                return null;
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
            // a class and the class of its companion object have the same name; the MODULE flag tells them apart
            String simpleName = holder.getSimpleName();
            for (int i = 0; i < count; i++) {
                if (bytes[start[i]] == CLASS_SYMBOL) {
                    Reader reader = new Reader(bytes, dataStart(bytes, start, i));
                    int nameRef = reader.nat();
                    reader.nat(); // owner
                    long flags = reader.longNat();
                    if (simpleName.equals(name(bytes, start, nameRef)) && ((flags & MODULE) != 0) == isObject) {
                        return new Pickle(bytes, start, i);
                    }
                }
            }
            return null;
        }

        int tag(int index) {
            return bytes[start[index]];
        }

        List<Member> members() {
            List<Member> result = new ArrayList<>();
            for (int i = 0; i < start.length; i++) {
                if (tag(i) != VAL_SYMBOL) {
                    continue;
                }
                Reader reader = new Reader(bytes, dataStart(bytes, start, i));
                int nameRef = reader.nat();
                int ownerRef = reader.nat();
                if (ownerRef != classIndex) {
                    continue;
                }
                long flags = reader.longNat();
                int infoRef = reader.nat();
                int refTag = tag(infoRef);
                boolean hasPrivateWithin = refTag >= FIRST_SYMBOL_TAG && refTag <= LAST_SYMBOL_REF_TAG;
                if (hasPrivateWithin) {
                    infoRef = reader.nat(); // the first reference was the private-within symbol
                }
                String name = name(bytes, start, nameRef);
                // scalac names the field of a val after the val with a space at the end
                result.add(new Member(name.trim(), name.endsWith(" "), flags, hasPrivateWithin, infoRef));
            }
            return result;
        }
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
            return (int) longNat();
        }

        long longNat() {
            long value = 0;
            int b;
            do {
                b = bytes[position++];
                value = (value << 7) + (b & 0x7f);
            } while ((b & 0x80) != 0);
            return value;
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
