/**
Open Bank Project - API
Copyright (C) 2011-2026, TESOBE GmbH.

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

Email: contact@tesobe.com
TESOBE GmbH.
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)

  */

package com.openbankproject.commons.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the mixin forwarders of a class, and the order of its methods, by
 * reading its bytecode.
 *
 * A class may not define a concrete method of its trait itself. For each such
 * method, scalac adds a method to the class that only passes its arguments on
 * to the trait's method. Java reflection cannot tell such a forwarder from a method
 * written in the class, but its body can.
 *
 * This is Java rather than Scala because Scala 2.13 cannot read the sealed
 * interfaces of the java.lang.classfile API.
 */
public final class MixinForwarders {

    private MixinForwarders() {
    }

    /**
     * The forwarders of a class, each as its name, a space and its descriptor,
     * for example "getBank (Lcom/openbankproject/commons/model/BankId;Lscala/Option;)Lscala/concurrent/Future;".
     * Empty if the class file cannot be read.
     */
    public static Set<String> of(Class<?> clazz) throws IOException {
        Set<String> result = new HashSet<>();
        byte[] bytes = classBytes(clazz);
        if (bytes == null) {
            return result;
        }
        for (java.lang.classfile.MethodModel method : java.lang.classfile.ClassFile.of().parse(bytes).methods()) {
            String name = method.methodName().stringValue();
            java.util.Optional<java.lang.classfile.CodeModel> code = method.code();
            if (code.isPresent() && isForwarderBody(name, code.get())) {
                result.add(name + " " + method.methodType().stringValue());
            }
        }
        return result;
    }

    /**
     * The methods of a class in the order of its class file. For a class compiled
     * by scalac, that is the order they are written in. Each is given as its name,
     * a space and its descriptor. Java reflection gives methods in no set order.
     * Empty if the class file cannot be read.
     */
    public static List<String> methodOrder(Class<?> clazz) throws IOException {
        List<String> result = new java.util.ArrayList<>();
        byte[] bytes = classBytes(clazz);
        if (bytes != null) {
            for (java.lang.classfile.MethodModel method : java.lang.classfile.ClassFile.of().parse(bytes).methods()) {
                result.add(method.methodName().stringValue() + " " + method.methodType().stringValue());
            }
        }
        return result;
    }

    /**
     * The binary names of the classes nested directly in a class, in the order of
     * its InnerClasses attribute. Empty if the class file cannot be read.
     */
    public static List<String> nestedClassNames(Class<?> clazz) throws IOException {
        List<String> result = new java.util.ArrayList<>();
        byte[] bytes = classBytes(clazz);
        if (bytes == null) {
            return result;
        }
        java.lang.classfile.ClassModel model = java.lang.classfile.ClassFile.of().parse(bytes);
        String self = model.thisClass().asInternalName();
        java.util.Optional<java.lang.classfile.attribute.InnerClassesAttribute> attribute =
                model.findAttribute(java.lang.classfile.Attributes.innerClasses());
        if (attribute.isPresent()) {
            for (java.lang.classfile.attribute.InnerClassInfo info : attribute.get().classes()) {
                if (info.outerClass().isPresent() && info.outerClass().get().asInternalName().equals(self)) {
                    result.add(info.innerClass().asInternalName().replace('/', '.'));
                }
            }
        }
        return result;
    }

    /**
     * The names of the lazy vals a class gets from its traits. scalac gives the
     * class the field and a method "name$lzycompute". That method sets the field
     * by calling the static method "name$" of the trait's interface. A lazy val written in the
     * class itself computes its value in the class.
     * Empty if the class file cannot be read. The class file is read once for each class.
     */
    public static Set<String> mixedInLazyVals(Class<?> clazz) throws IOException {
        try {
            return MIXED_IN_LAZY_VALS.get(clazz);
        } catch (java.io.UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static final ClassValue<Set<String>> MIXED_IN_LAZY_VALS = new ClassValue<Set<String>>() {
        @Override
        protected Set<String> computeValue(Class<?> type) {
            try {
                return java.util.Collections.unmodifiableSet(readMixedInLazyVals(type));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
    };

    private static Set<String> readMixedInLazyVals(Class<?> clazz) throws IOException {
        Set<String> result = new HashSet<>();
        byte[] bytes = classBytes(clazz);
        if (bytes == null) {
            return result;
        }
        String suffix = "$lzycompute";
        for (java.lang.classfile.MethodModel method : java.lang.classfile.ClassFile.of().parse(bytes).methods()) {
            String name = method.methodName().stringValue();
            java.util.Optional<java.lang.classfile.CodeModel> code = method.code();
            if (!name.endsWith(suffix) || code.isEmpty()) {
                continue;
            }
            String valName = name.substring(0, name.length() - suffix.length());
            for (java.lang.classfile.CodeElement element : code.get().elementList()) {
                if (element instanceof java.lang.classfile.instruction.InvokeInstruction invoke
                        && invoke.opcode() == java.lang.classfile.Opcode.INVOKESTATIC
                        && invoke.isInterface()
                        && invoke.name().stringValue().equals(valName + "$")) {
                    result.add(valName);
                    break;
                }
            }
        }
        return result;
    }

    // No java.lang.classfile type may appear in a signature of this class. scalac reads the
    // signatures of the Java sources it compiles with, and it cannot load those types.
    private static byte[] classBytes(Class<?> clazz) throws IOException {
        ClassLoader loader = clazz.getClassLoader() != null ? clazz.getClassLoader() : ClassLoader.getSystemClassLoader();
        String resource = clazz.getName().replace('.', '/') + ".class";
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            if (stream == null) {
                return null;
            }
            return stream.readAllBytes();
        }
    }

    private static boolean isForwarderBody(String methodName, java.lang.classfile.CodeModel code) {
        List<java.lang.classfile.Instruction> instructions = new java.util.ArrayList<>();
        for (java.lang.classfile.CodeElement element : code.elementList()) {
            if (element instanceof java.lang.classfile.Instruction instruction) {
                instructions.add(instruction);
            }
        }
        int i = 0;
        while (i < instructions.size() && instructions.get(i) instanceof java.lang.classfile.instruction.LoadInstruction) {
            i++;
        }
        if (i >= instructions.size()
                || !(instructions.get(i) instanceof java.lang.classfile.instruction.InvokeInstruction invoke)
                || !invokesTraitMethod(methodName, invoke)) {
            return false;
        }
        i++;
        while (i < instructions.size()
                && instructions.get(i).opcode() == java.lang.classfile.Opcode.CHECKCAST) {
            i++;
        }
        return i == instructions.size() - 1
                && instructions.get(i) instanceof java.lang.classfile.instruction.ReturnInstruction;
    }

    // Scala 2.13 forwards to the static "name$" method of the trait's interface;
    // a forwarder may also call the interface's default method directly.
    private static boolean invokesTraitMethod(String methodName, java.lang.classfile.instruction.InvokeInstruction invoke) {
        String calledName = invoke.name().stringValue();
        if (!invoke.isInterface()) {
            return false;
        }
        java.lang.classfile.Opcode opcode = invoke.opcode();
        return (opcode == java.lang.classfile.Opcode.INVOKESTATIC && calledName.equals(methodName + "$"))
                || (opcode == java.lang.classfile.Opcode.INVOKESPECIAL && calledName.equals(methodName));
    }
}
