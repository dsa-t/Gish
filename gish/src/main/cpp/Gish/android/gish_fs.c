/*
 * File access for game data that stays in a user-selected folder or ZIP file.
 *
 * gishDataPath is a private writable directory then. Files found there (saves,
 * recordings, edited levels) take precedence; other reads are served by GishData.
 * With an ordinary data directory GishData has nothing mounted.
 */

#define _BSD_SOURCE // funopen()

#include <errno.h>
#include <limits.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "../config.h"
#include "../sdl/file.h"

#undef fopen
#undef SDL_RWFromFile

typedef struct {
    char *data;
    size_t size;
    size_t position;
} MemoryFile;

static int memoryRead(void *cookie, char *buffer, int length)
{
    MemoryFile *file = cookie;
    size_t left = file->size - file->position;
    if ((size_t)length > left)
        length = (int)left;
    memcpy(buffer, file->data + file->position, length);
    file->position += length;
    return length;
}

static fpos_t memorySeek(void *cookie, fpos_t offset, int whence)
{
    MemoryFile *file = cookie;
    if (whence == SEEK_CUR)
        offset += file->position;
    else if (whence == SEEK_END)
        offset += file->size;
    if (offset < 0 || (size_t)offset > file->size) {
        errno = EINVAL;
        return -1;
    }
    file->position = offset;
    return offset;
}

static int memoryClose(void *cookie)
{
    MemoryFile *file = cookie;
    free(file->data);
    free(file);
    return 0;
}

// Returns the part of path below root, or NULL if it is elsewhere.
static const char *below(const char *path, const char *root)
{
    size_t length = strlen(root);
    while (length > 0 && root[length - 1] == '/')
        length--;
    if (strncmp(path, root, length) != 0 || (path[length] != '/' && path[length] != 0))
        return NULL;
    path += length;
    while (*path == '/')
        path++;
    return path;
}

// Converts a path used by the game into a path relative to the data directory.
static int dataPath(const char *path, char result[PATH_MAX])
{
    char root[PATH_MAX], cwd[PATH_MAX];
    const char *relative, *directory;

    if (gishDataPath == NULL || realpath(gishDataPath, root) == NULL)
        return 0;
    if (path[0] == '/') {
        relative = below(path, gishDataPath);
        if (relative == NULL)
            relative = below(path, root);
        return relative != NULL && snprintf(result, PATH_MAX, "%s", relative) < PATH_MAX;
    }
    if (getcwd(cwd, sizeof(cwd)) == NULL || (directory = below(cwd, root)) == NULL)
        return 0;
    return snprintf(result, PATH_MAX, "%s%s%s", directory, *directory && *path ? "/" : "", path) < PATH_MAX;
}

static jclass dataClass(JNIEnv *env)
{
    jclass clazz = (*env)->FindClass(env, "ru/exlmoto/gish/GishData");
    if (clazz == NULL)
        (*env)->ExceptionClear(env);
    return clazz;
}

static FILE *openData(const char *path)
{
    JNIEnv *env = SDL_AndroidGetJNIEnv();
    jclass clazz = dataClass(env);
    FILE *result = NULL;

    if (clazz == NULL)
        return NULL;
    jmethodID method = (*env)->GetStaticMethodID(env, clazz, "readFile", "(Ljava/lang/String;)[B");
    jstring name = (*env)->NewStringUTF(env, path);
    jbyteArray bytes = (*env)->CallStaticObjectMethod(env, clazz, method, name);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    } else if (bytes != NULL) {
        MemoryFile *file = calloc(1, sizeof(MemoryFile));
        if (file != NULL) {
            file->size = (*env)->GetArrayLength(env, bytes);
            file->data = malloc(file->size ? file->size : 1);
            if (file->data != NULL) {
                (*env)->GetByteArrayRegion(env, bytes, 0, file->size, (jbyte *)file->data);
                result = funopen(file, memoryRead, NULL, memorySeek, memoryClose);
            }
            if (result == NULL)
                memoryClose(file);
        }
        (*env)->DeleteLocalRef(env, bytes);
    }
    (*env)->DeleteLocalRef(env, name);
    (*env)->DeleteLocalRef(env, clazz);
    return result;
}

FILE *gish_fopen(const char *filename, const char *mode)
{
    char path[PATH_MAX];
    FILE *file = fopen(filename, mode);

    if (file != NULL || mode[0] != 'r' || strchr(mode, '+') != NULL || errno != ENOENT)
        return file;
    if (dataPath(filename, path))
        file = openData(path);
    if (file == NULL)
        errno = ENOENT;
    return file;
}

SDL_RWops *gish_SDL_RWFromFile(const char *filename, const char *mode)
{
    FILE *file = gish_fopen(filename, mode);
    if (file == NULL) {
        SDL_SetError("Couldn't open %s", filename);
        return NULL;
    }
    SDL_RWops *result = SDL_RWFromFP(file, SDL_TRUE);
    if (result == NULL)
        fclose(file);
    return result;
}

int gish_listfiles(const char *filespec, char filelist[1024][32], int count, int directories)
{
    char path[PATH_MAX];
    JNIEnv *env = SDL_AndroidGetJNIEnv();
    jclass clazz;

    if (!dataPath("", path) || (clazz = dataClass(env)) == NULL)
        return count;
    jmethodID method = (*env)->GetStaticMethodID(env, clazz, "listFiles",
            "(Ljava/lang/String;Z)[Ljava/lang/String;");
    jstring directory = (*env)->NewStringUTF(env, path);
    jobjectArray names = (*env)->CallStaticObjectMethod(env, clazz, method, directory, (jboolean)directories);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    } else if (names != NULL) {
        jsize length = (*env)->GetArrayLength(env, names);
        for (jsize i = 0; i < length && count < 1023; i++) {
            jstring javaName = (*env)->GetObjectArrayElement(env, names, i);
            const char *name = (*env)->GetStringUTFChars(env, javaName, NULL);
            int known = strlen(name) >= 32 || !checkfilespec((char *)filespec, (char *)name);
            for (int j = 0; j < count && !known; j++)
                known = strcmp(filelist[j], name) == 0;
            if (!known)
                strcpy(filelist[count++], name);
            (*env)->ReleaseStringUTFChars(env, javaName, name);
            (*env)->DeleteLocalRef(env, javaName);
        }
        (*env)->DeleteLocalRef(env, names);
    }
    (*env)->DeleteLocalRef(env, directory);
    (*env)->DeleteLocalRef(env, clazz);
    return count;
}
