package io.github.kyay10.kontinuity.multishot

import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode
internal object MultishotTransform {
  private const val COROUTINES_PKG = "kotlin/coroutines/jvm/internal"
  private const val CONTINUATION_IMPL = "$COROUTINES_PKG/ContinuationImpl"
  private val lambdaClasses =
    mapOf(
      "$COROUTINES_PKG/SuspendLambda" to "$COROUTINES_PKG/MultishotSuspendLambda",
      "$COROUTINES_PKG/RestrictedSuspendLambda" to "$COROUTINES_PKG/MultishotRestrictedSuspendLambda",
    )
  private val continuationClasses =
    lambdaClasses +
      mapOf(
        CONTINUATION_IMPL to "$COROUTINES_PKG/MultishotContinuationImpl",
        "$COROUTINES_PKG/RestrictedContinuationImpl" to "$COROUTINES_PKG/MultishotRestrictedContinuationImpl",
      )

  private val invokeCopiedDescriptor =
    Type.getMethodDescriptor(
      Type.getType(Any::class.java),
      Type.getType(Continuation::class.java),
      Type.getType(CoroutineContext::class.java),
      Type.getType(Any::class.java),
    )

  private val invokeSuspendDescriptor: String =
    Type.getMethodDescriptor(Type.getType(Any::class.java), Type.getType(Any::class.java))

  private val continuationImplConstructor: String =
    Type.getMethodDescriptor(
      Type.VOID_TYPE,
      Type.getType(Continuation::class.java),
      Type.getType(CoroutineContext::class.java),
    )

  fun transform(bytes: ByteArray): ByteArray? {
    val classNode = ClassNode()
    val classReader = ClassReader(bytes).apply { accept(classNode, 0) }
    if (classNode.name in continuationClasses.values) return null
    val newSuper = continuationClasses[classNode.superName] ?: return null
    // If this is a continuation that'll get inlined later, don't transform it
    // Otherwise inliner errors out
    // This doesn't affect performance because these continuations are only used by the compiler
    if (classNode.methods.any { it.name == $$$"invokeSuspend$$forInline" }) return null
    val constructor = classNode.methods.single { it.name == "<init>" }
    val fields = classNode.fields.filter { it.access and ACC_STATIC == 0 }

    val classWriter = ClassWriter(classReader, 0)

    val visitor =
      object : ClassVisitor(ASM9, classWriter) {
        override fun visit(
          version: Int,
          access: Int,
          name: String,
          signature: String?,
          superName: String,
          interfaces: Array<out String?>,
        ) {
          super.visit(version, access, name, signature, newSuper, interfaces)
        }

        override fun visitMethod(
          access: Int,
          name: String?,
          descriptor: String?,
          signature: String?,
          exceptions: Array<out String?>?,
        ): MethodVisitor =
          object : MethodVisitor(ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
            override fun visitMethodInsn(
              opcode: Int,
              owner: String?,
              name: String?,
              descriptor: String?,
              isInterface: Boolean,
            ) =
              super.visitMethodInsn(
                opcode,
                continuationClasses[owner]?.takeIf { name == "<init>" } ?: owner,
                name,
                descriptor,
                isInterface,
              )
          }

        override fun visitEnd() {
          // No chance that this'll be a pre-existing constructor
          val copyConstructorDescriptor =
            Type.getMethodDescriptor(
              Type.VOID_TYPE,
              Type.getObjectType(classNode.name),
              Type.getType(Continuation::class.java),
              Type.getType(CoroutineContext::class.java),
            )
          // add copy constructor
          visitMethod(ACC_PUBLIC or ACC_SYNTHETIC, "<init>", copyConstructorDescriptor, null, null).apply {
            visitParameter("template", 0)
            visitParameter("completion", 0)
            visitParameter("context", 0)
            visitCode()
            // copy fields from this to created instance
            for (field in fields) {
              visitVarInsn(ALOAD, 0)
              visitVarInsn(ALOAD, 1)
              visitFieldInsn(GETFIELD, classNode.name, field.name, field.desc)
              visitFieldInsn(PUTFIELD, classNode.name, field.name, field.desc)
            }
            visitVarInsn(ALOAD, 0)
            val (superCallIndex, superCall) =
              constructor.instructions.withIndex().first { it.value.opcode == INVOKESPECIAL }
            if (classNode.superName in lambdaClasses) {
              // find arity from super constructor call
              val arityInsn = constructor.instructions[superCallIndex - 2]
              arityInsn.clone(null).accept(this)
            }
            // load completion
            visitVarInsn(ALOAD, 2)
            if (classNode.superName == CONTINUATION_IMPL) {
              // load context
              visitVarInsn(ALOAD, 3)
              visitMethodInsn(INVOKESPECIAL, CONTINUATION_IMPL, "<init>", continuationImplConstructor, false)
            } else {
              // call super constructor
              superCall.clone(null).accept(this)
            }
            visitInsn(RETURN)
            // this and 3 arguments. Either for a field value (might be 2-long if double or long) or arity + completion
            visitMaxs(3, 4)
            visitEnd()
          }
          // add invokeCopied method
          visitMethod(ACC_PUBLIC or ACC_SYNTHETIC or ACC_FINAL, "invokeCopied", invokeCopiedDescriptor, null, null)
            .apply {
              visitParameter("completion", 0)
              visitParameter("context", 0)
              visitParameter("result", 0)
              visitCode()
              // create new instance of this class
              visitTypeInsn(NEW, classNode.name)
              visitInsn(DUP)
              // Call copy constructor
              visitVarInsn(ALOAD, 0)
              visitVarInsn(ALOAD, 1)
              visitVarInsn(ALOAD, 2)
              visitMethodInsn(INVOKESPECIAL, classNode.name, "<init>", copyConstructorDescriptor, false)
              visitVarInsn(ALOAD, 3)
              visitMethodInsn(INVOKEVIRTUAL, classNode.name, "invokeSuspend", invokeSuspendDescriptor, false)
              visitInsn(ARETURN)
              visitMaxs(5, 4)
              visitEnd()
            }
          super.visitEnd()
        }
      }

    classReader.accept(visitor, 0)
    return classWriter.toByteArray()
  }
}