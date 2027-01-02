package ru.exlmoto.gish;

import android.content.ContentResolver;
import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Serves game data from a user-selected folder or ZIP file without copying it.
 * readFile() and listFiles() are called by gish_fs.c.
 */
final class GishData {
    private static final String TAG = "GishData";
    private static final String REQUIRED_FILE = "texture/face.tga";
    private static final String[] WRITABLE_DIRECTORIES = {
            "block", "level", "movie", "player", "replay"
    };

    private static final class Node {
        final boolean directory;
        final String id; // Document ID or ZIP entry name

        Node(boolean directory, String id) {
            this.directory = directory;
            this.id = id;
        }
    }

    private abstract static class Source {
        abstract Map<String, Node> children(String directory) throws IOException;
        abstract byte[] read(Node file) throws IOException;
        void close() {
        }

        final Node find(String path) throws IOException {
            int slash = path.lastIndexOf('/');
            Map<String, Node> siblings = children(slash < 0 ? "" : path.substring(0, slash));
            return siblings == null ? null : siblings.get(path.substring(slash + 1));
        }
    }

    private static final class FolderSource extends Source {
        private final ContentResolver resolver;
        private final Uri tree;
        private final Map<String, Map<String, Node>> cache = new HashMap<>();

        FolderSource(ContentResolver resolver, Uri tree) {
            this.resolver = resolver;
            this.tree = tree;
        }

        @Override
        Map<String, Node> children(String directory) throws IOException {
            if (cache.containsKey(directory)) {
                return cache.get(directory);
            }
            String id;
            if (directory.isEmpty()) {
                id = DocumentsContract.getTreeDocumentId(tree);
            } else {
                Node node = find(directory);
                if (node == null || !node.directory) {
                    return null;
                }
                id = node.id;
            }
            String[] columns = {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            Map<String, Node> children = new HashMap<>();
            Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
            try (Cursor cursor = resolver.query(uri, columns, null, null, null)) {
                if (cursor == null) {
                    throw new IOException("Cannot read the selected folder");
                }
                while (cursor.moveToNext()) {
                    String name = cursor.getString(1);
                    if (isValidName(name)) {
                        children.put(name, new Node(DocumentsContract.Document.MIME_TYPE_DIR
                                .equals(cursor.getString(2)), cursor.getString(0)));
                    }
                }
            }
            cache.put(directory, children);
            return children;
        }

        @Override
        byte[] read(Node file) throws IOException {
            Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, file.id);
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null) {
                    throw new IOException("Cannot open a file in the selected folder");
                }
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        }
    }

    private static final class ZipSource extends Source {
        private final ParcelFileDescriptor descriptor;
        private final GishZip zip;
        private final Map<String, Map<String, Node>> directories = new HashMap<>();

        ZipSource(ContentResolver resolver, Uri uri) throws IOException {
            descriptor = resolver.openFileDescriptor(uri, "r");
            if (descriptor == null) {
                throw new IOException("Cannot open the selected file");
            }
            try {
                zip = new GishZip(new FileInputStream(descriptor.getFileDescriptor()).getChannel());
                index();
            } catch (IOException | RuntimeException e) {
                close();
                throw e;
            }
        }

        // The game folder may be nested inside the archive.
        private void index() {
            String root = null;
            for (String name : zip.names()) {
                if ((name.equals(REQUIRED_FILE) || name.endsWith("/" + REQUIRED_FILE))
                        && (root == null || name.length() - REQUIRED_FILE.length() < root.length())) {
                    root = name.substring(0, name.length() - REQUIRED_FILE.length());
                }
            }
            directories.put("", new HashMap<String, Node>());
            if (root == null) {
                return;
            }
            for (String name : zip.names()) {
                if (!name.startsWith(root)) {
                    continue;
                }
                String[] parts = name.substring(root.length()).split("/");
                String parent = "";
                for (int i = 0; i < parts.length && isValidName(parts[i]); i++) {
                    String path = parent.isEmpty() ? parts[i] : parent + "/" + parts[i];
                    boolean directory = i < parts.length - 1 || name.endsWith("/");
                    directories.get(parent).put(parts[i], new Node(directory, name));
                    if (directory && !directories.containsKey(path)) {
                        directories.put(path, new HashMap<String, Node>());
                    }
                    parent = path;
                }
            }
        }

        @Override
        Map<String, Node> children(String directory) {
            return directories.get(directory);
        }

        @Override
        byte[] read(Node file) throws IOException {
            return zip.read(file.id);
        }

        @Override
        void close() {
            try {
                descriptor.close();
            } catch (IOException e) {
                Log.w(TAG, "Cannot close the ZIP file", e);
            }
        }
    }

    private static Source source;

    static boolean isUri(String path) {
        return path.startsWith("content://");
    }

    /** Checks that the folder or ZIP file is accessible and contains game data. */
    static void check(Context context, Uri uri) throws IOException {
        open(context, uri).close();
    }

    /**
     * Makes the folder or ZIP file available to the game and returns the private
     * directory to run it in, which receives everything the game writes.
     */
    static synchronized String mount(Context context, Uri uri) throws IOException {
        Source opened = open(context, uri);
        File storage = context.getExternalFilesDir(null);
        if (storage == null) {
            storage = context.getFilesDir();
        }
        File directory = new File(storage, "user-" + Integer.toHexString(uri.toString().hashCode()));
        // The game changes into these directories, so they must exist on disk.
        makeDirectory(directory);
        for (String name : WRITABLE_DIRECTORIES) {
            makeDirectory(new File(directory, name));
        }
        mirrorDirectories(opened, "", directory, 0);
        source = opened;
        return directory.getAbsolutePath() + "/";
    }

    /** Persists read access to the selection and drops access to earlier ones. */
    static void keepAccess(ContentResolver resolver, Uri uri) {
        for (UriPermission permission : resolver.getPersistedUriPermissions()) {
            if (!permission.getUri().equals(uri)) {
                releaseAccess(resolver, permission.getUri());
            }
        }
    }

    static void releaseAccess(ContentResolver resolver, Uri uri) {
        try {
            resolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            Log.w(TAG, "No permission to release: " + uri, e);
        }
    }

    @SuppressWarnings("unused") // JNI
    static synchronized byte[] readFile(String path) {
        if (source == null) {
            return null;
        }
        try {
            Node node = source.find(path);
            return node == null || node.directory ? null : source.read(node);
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Cannot read " + path, e);
            return null;
        }
    }

    @SuppressWarnings("unused") // JNI
    static synchronized String[] listFiles(String path, boolean directories) {
        List<String> names = new ArrayList<>();
        if (source != null) {
            try {
                Map<String, Node> children = source.children(path);
                if (children != null) {
                    for (Map.Entry<String, Node> child : children.entrySet()) {
                        if (child.getValue().directory == directories) {
                            names.add(child.getKey());
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Cannot list " + path, e);
            }
        }
        return names.toArray(new String[0]);
    }

    private static Source open(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getApplicationContext().getContentResolver();
        List<String> segments = uri.getPathSegments();
        boolean folder = !segments.isEmpty() && segments.get(0).equals("tree");
        Source opened = folder ? new FolderSource(resolver, uri) : new ZipSource(resolver, uri);
        Node required = opened.find(REQUIRED_FILE);
        if (required == null || required.directory) {
            opened.close();
            throw new IOException(context.getString(R.string.data_missing));
        }
        return opened;
    }

    private static void mirrorDirectories(Source from, String path, File to, int depth) throws IOException {
        Map<String, Node> children = from.children(path);
        if (children == null || depth >= 3) {
            return;
        }
        for (Map.Entry<String, Node> child : children.entrySet()) {
            if (child.getValue().directory) {
                File directory = new File(to, child.getKey());
                makeDirectory(directory);
                mirrorDirectories(from, path.isEmpty() ? child.getKey() : path + "/" + child.getKey(),
                        directory, depth + 1);
            }
        }
    }

    private static boolean isValidName(String name) {
        return name != null && !name.isEmpty() && !name.equals(".") && !name.equals("..")
                && name.indexOf('/') < 0;
    }

    private static void makeDirectory(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create " + directory);
        }
    }
}
