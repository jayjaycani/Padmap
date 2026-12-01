package com.padmap

object Evdev {
    @JvmStatic external fun listDevices(): String
    @JvmStatic external fun open(path: String): Int
    @JvmStatic external fun grab(fd: Int, on: Boolean): Int
    @JvmStatic external fun absInfo(fd: Int, code: Int): IntArray?
    @JvmStatic external fun read(fd: Int, out: IntArray, timeoutMs: Int): Int
    @JvmStatic external fun close(fd: Int)

    const val EV_SYN = 0
    const val EV_KEY = 1
    const val EV_ABS = 3
}
