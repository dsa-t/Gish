#ifndef GISH_FS_H
#define GISH_FS_H

// Included by config.h to intercept file access in the game sources.

#include <stdio.h>
#include <SDL_rwops.h>

FILE *gish_fopen(const char *filename, const char *mode);
SDL_RWops *gish_SDL_RWFromFile(const char *filename, const char *mode);

// Appends matching files of the selected folder or ZIP to a listfiles() result.
int gish_listfiles(const char *filespec, char filelist[1024][32], int count, int directories);

#define fopen(filename, mode) gish_fopen(filename, mode)
#define SDL_RWFromFile(filename, mode) gish_SDL_RWFromFile(filename, mode)

#endif // GISH_FS_H
