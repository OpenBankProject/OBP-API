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
 * Finds the mixin forwarders of a class by reading its bytecode.
 *
 * For each concrete method of a trait that a class does not define itself,
 * scalac adds a method to the class that only passes its arguments on to the
 * trait's method. Java reflection cannot tell such a forwarder from a method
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
        ClassLoader loader = clazz.getClassLoader() != null ? clazz.getClassLoader() : ClassLoader.getSystemClassLoader();
        String resource = clazz.getName().replace('.', '/') + ".class";
        byte[] bytes;
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            if (stream == null) {
                return result;
            }
            bytes = stream.readAllBytes();
        }
        java.lang.classfile.ClassModel model = java.lang.classfile.ClassFile.of().parse(bytes);
        for (java.lang.classfile.MethodModel method : model.methods()) {
            String name = method.methodName().stringValue();
            java.util.Optional<java.lang.classfile.CodeModel> code = method.code();
            if (code.isPresent() && isForwarderBody(name, code.get())) {
                result.add(name + " " + method.methodType().stringValue());
            }
        }
        return result;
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
