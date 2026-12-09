package com.wangzan101.mika.cap.phone.shell

import android.os.IBinder
import com.wangzan101.mika.shell.IMikaShell
import org.junit.Assert.*
import org.junit.Test

class ShizukuDelegationTest {
    @Test fun compilerGeneratedForwardingCoversEveryAidlMethodAndPreservesReflectedConstructors() {
        val type = ShizukuShellUserService::class.java
        for (method in IMikaShell::class.java.methods) {
            val exposed = type.getMethod(method.name, *method.parameterTypes)
            assertEquals(method.returnType, exposed.returnType)
            assertEquals("AIDL method ${method.name} must be generated or explicitly overridden on the wrapper",
                type, exposed.declaringClass)
        }
        assertNotNull(type.getConstructor()); assertNotNull(type.getConstructor(android.content.Context::class.java))
        assertEquals(IBinder::class.java, type.getDeclaredMethod("asBinder").returnType)
        assertNotNull(type.getDeclaredMethod("onTransact", Int::class.javaPrimitiveType, android.os.Parcel::class.java,
            android.os.Parcel::class.java, Int::class.javaPrimitiveType))
    }
}
