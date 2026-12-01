// Đọc tay cầm trực tiếp từ /dev/input (chạy với quyền shell qua Shizuku)
#include <jni.h>
#include <linux/input.h>
#include <fcntl.h>
#include <unistd.h>
#include <dirent.h>
#include <string.h>
#include <stdio.h>
#include <errno.h>
#include <poll.h>
#include <sys/ioctl.h>

#define LBITS (sizeof(long) * 8)
#define NLONGS(x) (((x) + LBITS - 1) / LBITS)

static int test_bit(const unsigned long *a, int bit) {
    return (int)((a[bit / LBITS] >> (bit % LBITS)) & 1UL);
}

static void sanitize(char *s) {
    for (; *s; s++) if (*s < 32 || *s > 126 || *s == '|') *s = '_';
}

JNIEXPORT jstring JNICALL
Java_com_padmap_Evdev_listDevices(JNIEnv *env, jclass cls) {
    (void)cls;
    char out[8192];
    size_t len = 0;
    out[0] = 0;
    DIR *d = opendir("/dev/input");
    if (!d) {
        snprintf(out, sizeof out, "ERR|opendir: %s|0\n", strerror(errno));
        return (*env)->NewStringUTF(env, out);
    }
    struct dirent *e;
    while ((e = readdir(d))) {
        if (strncmp(e->d_name, "event", 5) != 0) continue;
        char path[300];
        snprintf(path, sizeof path, "/dev/input/%s", e->d_name);
        char name[256] = "?";
        int pad = 0;
        int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd < 0) {
            snprintf(name, sizeof name, "<%s>", strerror(errno));
        } else {
            ioctl(fd, EVIOCGNAME(sizeof name - 1), name);
            unsigned long keys[NLONGS(KEY_CNT)];
            unsigned long abs[NLONGS(ABS_CNT)];
            memset(keys, 0, sizeof keys);
            memset(abs, 0, sizeof abs);
            ioctl(fd, EVIOCGBIT(EV_KEY, sizeof keys), keys);
            ioctl(fd, EVIOCGBIT(EV_ABS, sizeof abs), abs);
            pad = test_bit(keys, BTN_GAMEPAD) && test_bit(abs, ABS_X);
            close(fd);
        }
        sanitize(name);
        int n = snprintf(out + len, sizeof out - len, "%s|%s|%d\n", path, name, pad);
        if (n < 0 || len + (size_t)n >= sizeof out) break;
        len += (size_t)n;
    }
    closedir(d);
    out[len] = 0;
    return (*env)->NewStringUTF(env, out);
}

JNIEXPORT jint JNICALL
Java_com_padmap_Evdev_open(JNIEnv *env, jclass cls, jstring jpath) {
    (void)cls;
    const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    int err = errno;
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return fd < 0 ? -err : fd;
}

JNIEXPORT jint JNICALL
Java_com_padmap_Evdev_grab(JNIEnv *env, jclass cls, jint fd, jboolean on) {
    (void)env; (void)cls;
    return ioctl(fd, EVIOCGRAB, on ? 1 : 0) < 0 ? -errno : 0;
}

// Trả về [min, max, flat, value] hoặc null
JNIEXPORT jintArray JNICALL
Java_com_padmap_Evdev_absInfo(JNIEnv *env, jclass cls, jint fd, jint code) {
    (void)cls;
    struct input_absinfo ai;
    if (code < 0 || code > ABS_MAX) return NULL;
    if (ioctl(fd, EVIOCGABS(code), &ai) < 0) return NULL;
    jint v[4] = { ai.minimum, ai.maximum, ai.flat, ai.value };
    jintArray arr = (*env)->NewIntArray(env, 4);
    (*env)->SetIntArrayRegion(env, arr, 0, 4, v);
    return arr;
}

// Đọc sự kiện vào out theo bộ ba (type, code, value). Trả về số sự kiện, 0 nếu hết giờ, âm nếu lỗi.
JNIEXPORT jint JNICALL
Java_com_padmap_Evdev_read(JNIEnv *env, jclass cls, jint fd, jintArray out, jint timeoutMs) {
    (void)cls;
    struct pollfd p = { .fd = fd, .events = POLLIN };
    int r = poll(&p, 1, timeoutMs);
    if (r < 0) return errno == EINTR ? 0 : -errno;
    if (r == 0) return 0;
    if (p.revents & (POLLERR | POLLHUP | POLLNVAL)) return -EIO;
    struct input_event evs[64];
    ssize_t n = read(fd, evs, sizeof evs);
    if (n < 0) return errno == EINTR || errno == EAGAIN ? 0 : -errno;
    int cnt = (int)(n / (ssize_t)sizeof(struct input_event));
    int cap = (*env)->GetArrayLength(env, out) / 3;
    if (cnt > cap) cnt = cap;
    jint buf[64 * 3];
    for (int i = 0; i < cnt; i++) {
        buf[i * 3] = evs[i].type;
        buf[i * 3 + 1] = evs[i].code;
        buf[i * 3 + 2] = evs[i].value;
    }
    (*env)->SetIntArrayRegion(env, out, 0, cnt * 3, buf);
    return cnt;
}

JNIEXPORT void JNICALL
Java_com_padmap_Evdev_close(JNIEnv *env, jclass cls, jint fd) {
    (void)env; (void)cls;
    close(fd);
}
