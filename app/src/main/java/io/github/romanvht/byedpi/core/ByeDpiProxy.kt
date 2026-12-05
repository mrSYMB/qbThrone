package io.github.romanvht.byedpi.core

/**
 * JNI bridge to the ByeDPI native engine bundled as libbyedpi.so.
 *
 * The native symbols are bound to this exact package and class name, so this
 * file must stay at Java_io_github_romanvht_byedpi_core_ByeDpiProxy.
 */
class ByeDpiProxy {

    companion object {
        init {
            System.loadLibrary("byedpi")
        }
    }

    fun startProxy(args: Array<String>): Int = jniStartProxy(args)

    fun stopProxy(): Int = jniStopProxy()

    private external fun jniStartProxy(args: Array<String>): Int

    private external fun jniStopProxy(): Int
}
