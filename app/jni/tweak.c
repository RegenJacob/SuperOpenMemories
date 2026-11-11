/*
 * libtweak.so: the app's only native code. Thin JNI wrappers around the camera's OSAL message
 * services; all tweak logic lives in Java (io.github.a6000.tweak.Native and its users).
 *
 * Message layouts are from OpenMemories-Platform (MIT, ma1co): api/shell.c, drivers/backup.c,
 * drivers/backup_senser.c, drivers/mem.c.
 *
 * Built with -nostdlib against native/stubs, so every libc call must exist in the camera's
 * Android 2.3 bionic.
 */
#include <fcntl.h>
#include <jni.h>
#include <stdarg.h>
#include <stddef.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

/* libosal_uipc.so */
int osal_free_msg(int type, void *addr);
int osal_snd_msg(int type, void *addr);
int osal_snd_sync_msg(int type, void *addr);
int osal_valloc_msg_wait(int type, void **addr, int len, int flag);

#define OSAL_MSG_BOOTIN 0x94020A
#define OSAL_MSG_BACKUP 0x3E014D
#define OSAL_MSG_BACKUP_SENSER 0x3E0166

/*
 * Debug trace (make TRACE=1): one line per step appended to the memory card and fsync'd, so the
 * last line survives a camera reset.
 */
#ifdef A6K_TRACE
#include <stdio.h>
static void trace(const char *fmt, ...)
{
    char buf[200];
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(buf, sizeof(buf) - 1, fmt, ap);
    va_end(ap);
    if (n < 0) return;
    if (n > (int) sizeof(buf) - 2) n = sizeof(buf) - 2;
    buf[n++] = '\n';
    int fd = open("/sdcard/A6KTRACE.TXT", O_WRONLY | O_CREAT | O_APPEND, 0666);
    if (fd < 0) return;
    write(fd, buf, n);
    fsync(fd);
    close(fd);
}
#define TRACE(...) trace(__VA_ARGS__)
#else
#define TRACE(...) ((void) 0)
#endif

#define BACKUP_ERROR_READ_ONLY 3
#define PRESET_DATA_MAX_SIZE 0x100000

static void throw_new(JNIEnv *env, const char *clazz, const char *msg)
{
    (*env)->ThrowNew(env, (*env)->FindClass(env, clazz), msg);
}

static void throw_native(JNIEnv *env, const char *msg)
{
    throw_new(env, "io/github/a6000/tweak/NativeException", msg);
}

/* ---- shell: hand a command to Sony's root "bootin" daemon (fire and forget) ---- */

static int shell_exec_async(const char *cmd)
{
    size_t len = strlen(cmd);
    if (len > 255)
        return -1;

    char *msg;
    int err = osal_valloc_msg_wait(OSAL_MSG_BOOTIN, (void **) &msg, sizeof(int) + len + 1, 1);
    if (err) return err;

    ((int *) msg)[0] = 0x940005;
    memcpy(msg + sizeof(int), cmd, len + 1);

    /* Async messages are freed by the receiver. */
    return osal_snd_msg(OSAL_MSG_BOOTIN, msg);
}

/* ---- backup: the settings store (Backup.bin) ---- */

struct backup_msg {
    int function;
    int result;
    int arg_count;
    int type;
    int padding[2];
    int args[10];
};

static int backup_sync_msg(int function, int arg_count, ...)
{
    struct backup_msg *msg;
    TRACE("backup f=%d n=%d valloc", function, arg_count);
    if (osal_valloc_msg_wait(OSAL_MSG_BACKUP, (void **) &msg, sizeof(*msg), 1))
        return -1;
    TRACE("backup msg=%p", (void *) msg);

    memset(msg, 0, sizeof(*msg));
    msg->function = function;
    msg->arg_count = arg_count;
    msg->type = OSAL_MSG_BACKUP;

    va_list ap;
    va_start(ap, arg_count);
    for (int i = 0; i < arg_count; i++)
        msg->args[i] = va_arg(ap, int);
    va_end(ap);

    TRACE("backup send args=%x,%x,%x", msg->args[0], msg->args[1], msg->args[2]);
    if (osal_snd_sync_msg(OSAL_MSG_BACKUP, msg))
        return -1;
    int result = msg->result;
    TRACE("backup result=%d free", result);
    if (osal_free_msg(OSAL_MSG_BACKUP, msg))
        return -1;
    TRACE("backup done");
    return result;
}

#define Backup_get_datasize(id) backup_sync_msg(0, 1, (id))
#define Backup_get_attribute(id) backup_sync_msg(2, 1, (id))
#define Backup_read(id, addr) backup_sync_msg(3, 2, (id), (int) (addr))
#define Backup_write(id, addr) backup_sync_msg(8, 3, (id) >> 16, (id), (int) (addr))
#define Backup_sync_all() backup_sync_msg(15, 0)

/* ---- backup_senser: preset data and the ID1 protection flag ---- */

#define SENSER_TYPE_ERROR 0
#define SENSER_TYPE_START 1
#define SENSER_TYPE_DONE 8
#define SENSER_TYPE_FREE 16
#define SENSER_TYPE_FREE_DONE 32

struct senser_msg {
    char type;
    char err;
    int data_len;
    int res_ptr;
    size_t res_len;
    union {
        struct {
            int write_ptr;
            size_t write_len;
            char data[0x128];
        };
        char read_data[0x130];
    };
};

static int senser_send(struct senser_msg *data)
{
    void *msg;
    TRACE("senser type=%d valloc", data->type);
    int err = osal_valloc_msg_wait(OSAL_MSG_BACKUP_SENSER, &msg, sizeof(*data), 1);
    if (err) return err;
    memcpy(msg, data, sizeof(*data));
    TRACE("senser send msg=%p", msg);
    err = osal_snd_sync_msg(OSAL_MSG_BACKUP_SENSER, msg);
    if (err) return err;
    memcpy(data, msg, sizeof(*data));
    TRACE("senser reply type=%d err=%d res_ptr=%x res_len=%u", data->type, data->err, data->res_ptr, (unsigned) data->res_len);
    return osal_free_msg(OSAL_MSG_BACKUP_SENSER, msg);
}

static int mem_read(void *buffer, int ptr, size_t len)
{
    TRACE("mem_read ptr=%x len=%u", ptr, (unsigned) len);
    int fd = open("/dev/mem", O_RDONLY, 0);
    TRACE("mem_read fd=%d", fd);
    if (fd == -1) return -1;
    void *mapped = mmap(NULL, len, PROT_READ, MAP_SHARED, fd, ptr);
    if (mapped == MAP_FAILED) {
        close(fd);
        return -1;
    }
    memcpy(buffer, mapped, len);
    munmap(mapped, len);
    return close(fd);
}

/* Read-mode senser command with one int argument. */
static int senser_read(int function, int arg, void *data, size_t *data_len)
{
    struct senser_msg msg;
    memset(&msg, 0, sizeof(msg));
    msg.type = SENSER_TYPE_START;
    ((int *) msg.data)[0] = (function << 16) | 0x603;
    ((int *) msg.data)[1] = arg;

    int err = senser_send(&msg);
    if (err) return err;

    if (msg.type == SENSER_TYPE_DONE && msg.res_len <= *data_len) {
        *data_len = msg.res_len;
        if (!msg.res_ptr) {
            if (data)
                memcpy(data, msg.read_data, msg.res_len);
            return 0;
        }
        if (data && (err = mem_read(data, msg.res_ptr, msg.res_len)))
            return err;
        msg.type = SENSER_TYPE_FREE;
        if ((err = senser_send(&msg)))
            return err;
        return msg.type == SENSER_TYPE_FREE_DONE ? 0 : msg.err;
    }
    return msg.type == SENSER_TYPE_ERROR ? msg.err : -1;
}

/* ---- JNI: io.github.a6000.tweak.Native ---- */

JNIEXPORT void JNICALL Java_io_github_a6000_tweak_Native_exec(JNIEnv *env, jclass clazz, jstring command)
{
    TRACE("exec");
    const char *cmd = (*env)->GetStringUTFChars(env, command, NULL);
    int err = shell_exec_async(cmd);
    (*env)->ReleaseStringUTFChars(env, command, cmd);
    if (err)
        throw_native(env, "shell_exec_async failed (command longer than 255 bytes?)");
}

JNIEXPORT jint JNICALL Java_io_github_a6000_tweak_Native_backupGetSize(JNIEnv *env, jclass clazz, jint id)
{
    TRACE("backupGetSize id=%x", id);
    return Backup_get_datasize(id);
}

JNIEXPORT jint JNICALL Java_io_github_a6000_tweak_Native_backupGetAttribute(JNIEnv *env, jclass clazz, jint id)
{
    TRACE("backupGetAttribute id=%x", id);
    return Backup_get_attribute(id);
}

JNIEXPORT jbyteArray JNICALL Java_io_github_a6000_tweak_Native_backupRead(JNIEnv *env, jclass clazz, jint id)
{
    TRACE("backupRead id=%x", id);
    int size = Backup_get_datasize(id);
    if (size <= 0) {
        throw_native(env, "Backup_get_datasize failed");
        return NULL;
    }
    char buf[size];
    if (Backup_read(id, buf) != size) {
        throw_native(env, "Backup_read failed");
        return NULL;
    }
    jbyteArray result = (*env)->NewByteArray(env, size);
    (*env)->SetByteArrayRegion(env, result, 0, size, (jbyte *) buf);
    return result;
}

JNIEXPORT void JNICALL Java_io_github_a6000_tweak_Native_backupWrite(JNIEnv *env, jclass clazz, jint id, jbyteArray value)
{
    TRACE("backupWrite id=%x", id);
    jsize size = (*env)->GetArrayLength(env, value);
    if (size != Backup_get_datasize(id)) {
        throw_native(env, "Wrong backup value size");
        return;
    }
    char buf[size];
    (*env)->GetByteArrayRegion(env, value, 0, size, (jbyte *) buf);
    int res = Backup_write(id, buf);
    if (res == -BACKUP_ERROR_READ_ONLY)
        throw_new(env, "io/github/a6000/tweak/NativeProtectionException", "Protection enabled");
    else if (res != size)
        throw_native(env, "Backup_write failed");
}

JNIEXPORT void JNICALL Java_io_github_a6000_tweak_Native_backupSyncAll(JNIEnv *env, jclass clazz)
{
    TRACE("backupSyncAll");
    Backup_sync_all();
}

JNIEXPORT jint JNICALL Java_io_github_a6000_tweak_Native_backupSetId1(JNIEnv *env, jclass clazz, jint value)
{
    TRACE("backupSetId1");
    size_t len = 1;
    return senser_read(15, value, NULL, &len);
}

JNIEXPORT jbyteArray JNICALL Java_io_github_a6000_tweak_Native_backupReadPresetData(JNIEnv *env, jclass clazz)
{
    TRACE("backupReadPresetData");
    size_t size = PRESET_DATA_MAX_SIZE;
    void *buf = mmap(NULL, size, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (buf == MAP_FAILED) {
        throw_native(env, "Out of memory");
        return NULL;
    }
    jbyteArray result = NULL;
    if (senser_read(5, 1, buf, &size))
        throw_native(env, "backup_senser preset data read failed");
    else {
        result = (*env)->NewByteArray(env, size);
        (*env)->SetByteArrayRegion(env, result, 0, size, buf);
    }
    munmap(buf, PRESET_DATA_MAX_SIZE);
    return result;
}
