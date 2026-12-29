package dev.denismasterherobrine.silicium.analysis;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

// Whether a class may change the vertices of an entity model's face where they are, instead of making a face of its own.
final class VertexWrites {
    static final String IN_PLACE = "changes a face in place";

    private VertexWrites() {
    }

    static String classify(byte[] bytes) {
        boolean[] found = new boolean[1];
        try {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        private boolean reads;
                        private boolean writes;
                        private boolean copies;

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String method, String desc, boolean isInterface) {
                            this.reads |= owner.equals(CompatProbes.MODEL_POLYGON);
                            this.copies |= method.equals("clone") || method.equals("copyOf") || method.equals("arraycopy");
                        }

                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            this.copies |= opcode == Opcodes.ANEWARRAY && type.equals(CompatProbes.MODEL_VERTEX);
                        }

                        @Override
                        public void visitInsn(int opcode) {
                            this.writes |= opcode == Opcodes.AASTORE;
                        }

                        @Override
                        public void visitEnd() {
                            found[0] |= this.reads && this.writes && !this.copies;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (RuntimeException e) {
            return IN_PLACE;
        }
        return found[0] ? IN_PLACE : "";
    }
}
