package ru.exlmoto.gish;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

final class GishDataImporter {
    interface Entry {
        String name();
        boolean isDirectory();
        List<Entry> children() throws IOException;
        InputStream open() throws IOException;
    }

    interface ProgressListener {
        void onProgress(long bytes, long files, long totalFiles);
    }

    private static class Plan {
        final Entry entry;
        final List<Plan> children = new ArrayList<>();

        Plan(Entry entry) {
            this.entry = entry;
        }
    }

    private static class Progress {
        final ProgressListener listener;
        long bytes;
        long files;
        long totalFiles;

        Progress(ProgressListener listener) {
            this.listener = listener;
        }

        void report() {
            listener.onProgress(bytes, files, totalFiles);
        }
    }

    static int progressValue(long files, long totalFiles) {
        if (totalFiles > 0) {
            return (int) Math.min(1000, Math.max(0, 1000.0 * files / totalFiles));
        }
        return 0;
    }

    static File importData(Entry root, File storage, ProgressListener listener) throws IOException {
        if (!root.isDirectory()) {
            throw new IOException("The selected item is not a folder");
        }
        Progress progress = new Progress(listener);
        Plan plan = prepare(root, 0, progress);
        progress.report();
        File destination = File.createTempFile("gish-import-", "", storage);
        if (!destination.delete() || !destination.mkdir()) {
            throw new IOException("Cannot create the import folder");
        }
        try {
            copyDirectory(plan, destination, progress);
            if (!new File(destination, "texture/face.tga").isFile()) {
                throw new IOException("The selected folder does not contain texture/face.tga");
            }
            return destination;
        } catch (IOException | RuntimeException e) {
            if (!deleteDirectory(destination)) {
                e.addSuppressed(new IOException("Could not remove the incomplete import"));
            }
            throw e;
        }
    }

    private static Plan prepare(Entry source, int depth, Progress progress) throws IOException {
        if (source.isDirectory() && depth > 64) {
            throw new IOException("Folder nesting is too deep");
        }
        Plan plan = new Plan(source);
        if (!source.isDirectory()) {
            progress.totalFiles++;
            return plan;
        }
        for (Entry entry : source.children()) {
            String name = entry.name();
            if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                    || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                throw new IOException("The selected folder contains an invalid file name");
            }
            plan.children.add(prepare(entry, depth + 1, progress));
        }
        return plan;
    }

    private static void copyDirectory(Plan source, File destination, Progress progress) throws IOException {
        for (Plan child : source.children) {
            Entry entry = child.entry;
            String name = entry.name();
            File target = new File(destination, name);
            if (entry.isDirectory()) {
                if (!target.mkdir()) {
                    throw new IOException("Cannot create folder: " + name);
                }
                copyDirectory(child, target, progress);
            } else {
                if (!target.createNewFile()) {
                    throw new IOException("Duplicate file: " + name);
                }
                try (InputStream input = entry.open(); FileOutputStream output = new FileOutputStream(target)) {
                    if (input == null) {
                        throw new IOException("Cannot open file: " + name);
                    }
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        output.write(buffer, 0, count);
                        progress.bytes += count;
                        progress.report();
                    }
                }
                progress.files++;
                progress.report();
            }
        }
    }

    private static boolean deleteDirectory(File file) {
        boolean success = true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                return false;
            }
            for (File child : children) {
                success &= deleteDirectory(child);
            }
        }
        return file.delete() && success;
    }
}
