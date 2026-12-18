package com.openbankproject.commons.util;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reads what Java reflection cannot see in a class compiled by Scala 2. It reads
 * the Scala signature that scalac 2 stores in the ScalaSignature annotation of
 * a top-level class. For an object, that is the annotation of its companion
 * class. It reads:
 * <ul>
 * <li>the methods declared with an empty parameter list, such as
 * {@code def isActive(): Boolean}, as opposed to {@code def isActive: Boolean}.
 * The bytecode of the two is the same.</li>
 * <li>the members that are not public in Scala: private, protected or private
 * to a package. scalac makes many of them public in the bytecode. Every
 * protected method of a trait is an example.</li>
 * <li>the members the class declares itself, as opposed to those its traits
 * add to the bytecode of the class.</li>
 * <li>the types of the constructor parameters as Scala writes them. The Java
 * signature has Object for a type argument that is a Scala value type, such as
 * the Int of Option[Int].</li>
 * </ul>
 * It reads only what it needs: the names, the class symbol, the symbols owned
 * by it, and the types of constructor parameters. The signature of a class
 * nested in an object is in the signature of the top-level class. Some classes
 * have no Scala 2 signature: a Java class, a local class, or a class compiled
 * by Scala 3. They give an empty set, or null where the answer is a list.
 */
public final class ScalaPickle {

    private static final int TERMNAME = 1;
    private static final int TYPENAME = 2;
    private static final int FIRST_SYMBOL_TAG = 3; // NONEsym
    private static final int TYPE_SYMBOL = 4; // a type parameter or an abstract type
    private static final int CLASS_SYMBOL = 6;
    private static final int VAL_SYMBOL = 8;
    private static final int EXTERNAL_REF = 9;
    private static final int LAST_SYMBOL_REF_TAG = 10; // EXTMODCLASSref
    private static final int TYPE_REF_TYPE = 16;
    private static final int METHOD_TYPE = 20;
    private static final int POLY_TYPE = 21; // the type of a method with type parameters
    private static final int ANNOTATED_TYPE = 42;
    private static final int EXISTENTIAL_TYPE = 48;

    // flags as the pickle stores them
    private static final long PRIVATE = 1L << 2;
    private static final long PROTECTED = 1L << 3;
    private static final long MODULE = 1L << 10;

    private ScalaPickle() {
    }

    /** The methods of the class declared with an empty parameter list. */
    public static Set<String> emptyParenMethods(Class<?> clazz) {
        return INFO.get(clazz).emptyParenMethods;
    }

    /**
     * The names of the members the class declares itself, so without the members it gets from its traits.
     * Null when the class has no Scala signature.
     */
    public static Set<String> declaredMembers(Class<?> clazz) {
        return INFO.get(clazz).declaredMembers;
    }

    /** A type as the Scala signature writes it: the full name of its symbol and its type arguments. */
    public static final class ScalaType {
        /** The full name of the symbol, such as scala.Int or scala.package.List; empty for a type that is not a reference to a symbol. */
        public final String symbol;
        /** Whether the symbol is a type parameter or an abstract type. */
        public final boolean isTypeParameter;
        public final List<ScalaType> args;

        ScalaType(String symbol, boolean isTypeParameter, List<ScalaType> args) {
            this.symbol = symbol;
            this.isTypeParameter = isTypeParameter;
            this.args = Collections.unmodifiableList(args);
        }

        @Override
        public String toString() {
            return args.isEmpty() ? symbol : symbol + args;
        }
    }

    /** A constructor parameter: its name as the bytecode writes it, and its type. */
    public static final class Parameter {
        public final String name;
        public final ScalaType type;

        Parameter(String name, ScalaType type) {
            this.name = name;
            this.type = type;
        }
    }

    /**
     * The constructors of the class in the order the class declares them, each as its parameter lists. Null when the
     * class has no Scala signature.
     */
    public static List<List<List<Parameter>>> constructors(Class<?> clazz) {
        return INFO.get(clazz).constructors;
    }

    /** The names of the members of the class that are private, protected or private to a package or class. */
    public static Set<String> nonPublicMembers(Class<?> clazz) {
        return INFO.get(clazz).nonPublicMembers;
    }

    /**
     * Whether the class declares a method of this name, with this many parameters, that is private, protected or
     * private to a package or class. An overload that is public and takes another number of parameters is told apart.
     */
    public static boolean isNonPublicMethod(Class<?> clazz, String name, int parameterCount) {
        return INFO.get(clazz).nonPublicMethods.contains(methodKey(name, parameterCount));
    }

    /**
     * The private, protected or package-private members of the class, each as its name, a slash and the number of
     * its parameters, as isNonPublicMethod looks them up.
     */
    public static Set<String> nonPublicMethods(Class<?> clazz) {
        return INFO.get(clazz).nonPublicMethods;
    }

    private static String methodKey(String name, int parameterCount) {
        return name + "/" + parameterCount;
    }

    // The answers for each class, read once. A class's signature does not change, and decoding it is too slow to
    // repeat for each value a response holds. A ClassValue lets a class that is no longer used be unloaded.
    private static final ClassValue<Info> INFO = new ClassValue<Info>() {
        @Override
        protected Info computeValue(Class<?> type) {
            return new Info(Pickle.of(type));
        }
    };

    private static final class Info {
        final Set<String> emptyParenMethods;
        final Set<String> declaredMembers;
        final Set<String> nonPublicMembers;
        final Set<String> nonPublicMethods;
        final List<List<List<Parameter>>> constructors;

        Info(Pickle pickle) {
            Set<String> emptyParen = new HashSet<>();
            Set<String> declared = new HashSet<>();
            Set<String> nonPublic = new HashSet<>();
            Set<String> nonPublicWithCount = new HashSet<>();
            List<List<List<Parameter>>> inits = new ArrayList<>();
            if (pickle != null) {
                for (Member member : pickle.members()) {
                    declared.add(member.name);
                    int methodType = pickle.withoutTypeParameters(member.infoRef);
                    // The field of a val is always private; the access of the val is on its getter.
                    if (!member.isField && ((member.flags & (PRIVATE | PROTECTED)) != 0 || member.hasPrivateWithin)) {
                        nonPublic.add(member.name);
                        int parameterCount = 0;
                        for (List<Parameter> list : pickle.parameterLists(methodType)) {
                            parameterCount += list.size();
                        }
                        nonPublicWithCount.add(methodKey(member.name, parameterCount));
                    }
                    if (member.name.equals("<init>")) {
                        List<List<Parameter>> lists = new ArrayList<>();
                        for (List<Parameter> list : pickle.parameterLists(member.infoRef)) {
                            lists.add(Collections.unmodifiableList(list));
                        }
                        inits.add(Collections.unmodifiableList(lists));
                    } else if (pickle.tag(methodType) == METHOD_TYPE) {
                        Reader type = new Reader(pickle.bytes, pickle.start[methodType] + 1);
                        int length = type.nat();
                        int end = type.position + length;
                        type.nat(); // the result type
                        if (type.position == end) { // no parameter symbols follow
                            emptyParen.add(member.name);
                        }
                    }
                }
            }
            this.emptyParenMethods = Collections.unmodifiableSet(emptyParen);
            this.nonPublicMembers = Collections.unmodifiableSet(nonPublic);
            this.nonPublicMethods = nonPublicWithCount;
            this.declaredMembers = pickle == null ? null : Collections.unmodifiableSet(declared);
            this.constructors = pickle == null ? null : Collections.unmodifiableList(inits);
        }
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

        // The signature is on the top-level class. The signature of a top-level object is on its companion class, the
        // class named without the final $.
        static Pickle of(Class<?> clazz) {
            boolean isObject = clazz.getName().endsWith("$");
            Class<?> enclosing;
            try {
                enclosing = clazz.getEnclosingClass();
            } catch (LinkageError | SecurityException e) {
                return null;
            }
            if (enclosing != null && (clazz.isAnonymousClass() || clazz.isLocalClass())) {
                return null; // a local class has no signature of its own
            }
            Class<?> top = clazz;
            while (top.getEnclosingClass() != null) {
                top = top.getEnclosingClass();
            }
            Class<?> holder = top;
            if (top.getName().endsWith("$")) {
                try {
                    holder = Class.forName(top.getName().substring(0, top.getName().length() - 1), false, clazz.getClassLoader());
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
            Class<?> target = enclosing == null ? holder : clazz;
            for (int i = 0; i < count; i++) {
                if (bytes[start[i]] == CLASS_SYMBOL && isSymbolOf(bytes, start, i, target, isObject)) {
                    return new Pickle(bytes, start, i);
                }
            }
            return null;
        }

        // Whether a class symbol stands for the class. Its name and MODULE flag must match, and the names of its
        // enclosing classes, up to a top-level class. The flag is not checked for those: Java may name the class
        // of a top-level object without its '$'. Two enclosing classes of the same names would compile to the
        // same JVM class name, so the names are enough there.
        private static boolean isSymbolOf(byte[] bytes, int[] start, int symbol, Class<?> clazz, boolean isObject) {
            int ref = symbol;
            Class<?> current = clazz;
            boolean checkModule = true;
            while (true) {
                if (ScalaPickle.tag(bytes, start, ref) != CLASS_SYMBOL) {
                    return false;
                }
                Reader reader = new Reader(bytes, dataStart(bytes, start, ref));
                int nameRef = reader.nat();
                int ownerRef = reader.nat();
                long flags = reader.longNat();
                if (!withoutFinalDollar(current.getSimpleName()).equals(name(bytes, start, nameRef))
                        || (checkModule && ((flags & MODULE) != 0) != isObject)) {
                    return false;
                }
                Class<?> outer = current.getEnclosingClass();
                if (outer == null) {
                    return ScalaPickle.tag(bytes, start, ownerRef) != CLASS_SYMBOL;
                }
                ref = ownerRef;
                current = outer;
                checkModule = false;
            }
        }

        private int end(int index) {
            Reader reader = new Reader(bytes, start[index] + 1);
            int length = reader.nat();
            return reader.position + length;
        }

        // the type of a method without its type parameters; any other type is given back as it is
        int withoutTypeParameters(int infoRef) {
            return tag(infoRef) == POLY_TYPE ? new Reader(bytes, dataStart(bytes, start, infoRef)).nat() : infoRef;
        }

        List<List<Parameter>> parameterLists(int infoRef) {
            List<List<Parameter>> lists = new ArrayList<>();
            int ref = infoRef;
            while (tag(ref) == METHOD_TYPE) {
                Reader reader = new Reader(bytes, dataStart(bytes, start, ref));
                int end = end(ref);
                int resultRef = reader.nat();
                List<Parameter> parameters = new ArrayList<>();
                while (reader.position < end) {
                    parameters.add(parameter(reader.nat()));
                }
                lists.add(parameters);
                ref = resultRef; // the next parameter list, or the class itself
            }
            return lists;
        }

        private Parameter parameter(int symbolRef) {
            Reader reader = new Reader(bytes, dataStart(bytes, start, symbolRef));
            int nameRef = reader.nat();
            reader.nat(); // owner
            reader.longNat(); // flags
            int infoRef = reader.nat();
            int refTag = tag(infoRef);
            if (refTag >= FIRST_SYMBOL_TAG && refTag <= LAST_SYMBOL_REF_TAG) {
                infoRef = reader.nat(); // the first reference was the private-within symbol
            }
            return new Parameter(name(bytes, start, nameRef).trim(), type(infoRef, 0));
        }

        private ScalaType type(int ref, int depth) {
            int tag = tag(ref);
            if (depth > 32) {
                return new ScalaType("", false, Collections.emptyList());
            }
            if (tag == TYPE_REF_TYPE) {
                Reader reader = new Reader(bytes, dataStart(bytes, start, ref));
                int end = end(ref);
                reader.nat(); // prefix
                int symbolRef = reader.nat();
                List<ScalaType> args = new ArrayList<>();
                while (reader.position < end) {
                    args.add(type(reader.nat(), depth + 1));
                }
                return new ScalaType(fullName(symbolRef, 0), tag(symbolRef) == TYPE_SYMBOL, args);
            }
            if (tag == ANNOTATED_TYPE || tag == EXISTENTIAL_TYPE) {
                return type(new Reader(bytes, dataStart(bytes, start, ref)).nat(), depth + 1); // the underlying type comes first
            }
            return new ScalaType("", false, Collections.emptyList());
        }

        // a symbol is written as its name and its owner, whether it is a reference to another class or a symbol of this one
        private String fullName(int symbolRef, int depth) {
            int tag = tag(symbolRef);
            if (tag <= FIRST_SYMBOL_TAG || tag > LAST_SYMBOL_REF_TAG || depth > 32) {
                return "";
            }
            Reader reader = new Reader(bytes, dataStart(bytes, start, symbolRef));
            String name = name(bytes, start, reader.nat());
            if (name.equals("<root>") || name.equals("<empty>")) {
                return "";
            }
            String owner = "";
            if (tag < EXTERNAL_REF || reader.position < end(symbolRef)) {
                owner = fullName(reader.nat(), depth + 1);
            }
            return owner.isEmpty() ? name : owner + "." + name;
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
                // The signature has the encoded name, such as data$u002Eid for `data.id`; the answers have the source's.
                // scalac names the field of a val after the val with a space at the end
                // decode turns <init> into "this", so a constructor keeps its name as it is.
                String sourceName = name.equals("<init>") ? name : scala.reflect.NameTransformer.decode(name.trim());
                result.add(new Member(sourceName, name.endsWith(" "), flags, hasPrivateWithin, infoRef));
            }
            return result;
        }
    }

    private static int tag(byte[] bytes, int[] start, int index) {
        return bytes[start[index]];
    }

    private static String withoutFinalDollar(String name) {
        return name.endsWith("$") ? name.substring(0, name.length() - 1) : name;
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
