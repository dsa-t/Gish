/************************************************************************************
** The MIT License (MIT)
**
** Copyright (c) 2017 EXL
** Copyright (c) 2016 Solexid
**
** Permission is hereby granted, free of charge, to any person obtaining a copy
** of this software and associated documentation files (the "Software"), to deal
** in the Software without restriction, including without limitation the rights
** to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
** copies of the Software, and to permit persons to whom the Software is
** furnished to do so, subject to the following conditions:
**
** The above copyright notice and this permission notice shall be included in all
** copies or substantial portions of the Software.
**
** THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
** IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
** FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
** AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
** LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
** OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
** SOFTWARE.
************************************************************************************/

package ru.exlmoto.gish;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class GishFilePickerActivity extends Activity {
    private static final int PICK_FOLDER = 1;
    private ImportTask importTask;
    private TextView progressDetails;
    private TextView progressMessage;
    private ProgressBar progressBar;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        importTask = (ImportTask) getLastNonConfigurationInstance();
        if (importTask != null) {
            showProgress();
            importTask.attach(this);
        } else if (state != null && state.getBoolean("importing")) {
            showError(getString(R.string.import_interrupted));
        } else if (state == null) {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(intent, PICK_FOLDER);
            } catch (ActivityNotFoundException e) {
                showError(getString(R.string.import_no_picker));
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FOLDER) {
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        File storage = getExternalFilesDir(null);
        if (storage == null) {
            showError(getString(R.string.import_no_storage));
            return;
        }
        showProgress();
        importTask = new ImportTask(getApplicationContext().getContentResolver(), data.getData(), storage);
        importTask.attach(this);
        importTask.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    private void showProgress() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        progressBar.setIndeterminate(true);
        layout.addView(progressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        progressMessage = new TextView(this);
        progressMessage.setText(R.string.import_preparing);
        layout.addView(progressMessage);
        progressDetails = new TextView(this);
        progressDetails.setVisibility(View.GONE);
        layout.addView(progressDetails);
        setContentView(layout);
    }

    private void updateProgress(long bytes, long files, long totalFiles) {
        progressBar.setIndeterminate(false);
        progressBar.setProgress(GishDataImporter.progressValue(files, totalFiles));
        progressMessage.setText(R.string.import_progress);
        progressDetails.setVisibility(View.VISIBLE);
        progressDetails.setText(getString(R.string.import_progress_details,
                files, totalFiles, Formatter.formatShortFileSize(this, bytes)));
    }

    private void showError(String message) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.import_failed)
                .setMessage(message)
                .setPositiveButton(R.string.button_ok, (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void importFinished(File directory, Exception error) {
        importTask = null;
        if (error != null) {
            Log.e("GishImport", "Game data import failed", error);
            showError(getString(R.string.import_failed_detail, error.getMessage()));
            return;
        }
        Intent result = new Intent();
        result.putExtra("GishPath", directory.getAbsolutePath() + "/");
        setResult(RESULT_OK, result);
        finish();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("importing", importTask != null);
        super.onSaveInstanceState(state);
    }

    @Override
    public Object onRetainNonConfigurationInstance() {
        if (importTask != null) {
            importTask.detach();
        }
        return importTask;
    }

    @Override
    protected void onDestroy() {
        if (importTask != null) {
            importTask.detach();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (importTask == null) {
            super.onBackPressed();
        }
    }

    private static class ImportTask extends AsyncTask<Void, ImportTask.ProgressUpdate, File> {
        private static class ProgressUpdate {
            final long bytes;
            final long files;
            final long totalFiles;

            ProgressUpdate(long bytes, long files, long totalFiles) {
                this.bytes = bytes;
                this.files = files;
                this.totalFiles = totalFiles;
            }
        }

        private final ContentResolver resolver;
        private final Uri tree;
        private final File storage;
        private GishFilePickerActivity activity;
        private Exception error;
        private File result;
        private boolean finished;
        private long lastPublishedAt;
        private ProgressUpdate latestProgress;

        ImportTask(ContentResolver resolver, Uri tree, File storage) {
            this.resolver = resolver;
            this.tree = tree;
            this.storage = storage;
        }

        void attach(GishFilePickerActivity activity) {
            this.activity = activity;
            if (finished) {
                activity.importFinished(result, error);
            } else if (latestProgress != null) {
                activity.updateProgress(latestProgress.bytes, latestProgress.files, latestProgress.totalFiles);
            }
        }

        void detach() {
            activity = null;
        }

        @Override
        protected File doInBackground(Void... ignored) {
            try {
                String rootId = DocumentsContract.getTreeDocumentId(tree);
                return GishDataImporter.importData(
                        new DocumentEntry(resolver, tree, rootId, "", true), storage,
                        (bytes, files, totalFiles) -> {
                            long now = SystemClock.elapsedRealtime();
                            if (lastPublishedAt == 0 || now - lastPublishedAt >= 250
                                    || (totalFiles > 0 && files == totalFiles)) {
                                lastPublishedAt = now;
                                publishProgress(new ProgressUpdate(bytes, files, totalFiles));
                            }
                        });
            } catch (IOException | SecurityException | IllegalArgumentException e) {
                error = e;
                return null;
            }
        }

        @Override
        protected void onProgressUpdate(ProgressUpdate... updates) {
            latestProgress = updates[0];
            if (activity != null) {
                activity.updateProgress(latestProgress.bytes, latestProgress.files, latestProgress.totalFiles);
            }
        }

        @Override
        protected void onPostExecute(File directory) {
            result = directory;
            finished = true;
            if (activity != null) {
                activity.importFinished(result, error);
            }
        }
    }

    private static class DocumentEntry implements GishDataImporter.Entry {
        private final ContentResolver resolver;
        private final Uri tree;
        private final String id;
        private final String name;
        private final boolean directory;

        DocumentEntry(ContentResolver resolver, Uri tree, String id, String name, boolean directory) {
            this.resolver = resolver;
            this.tree = tree;
            this.id = id;
            this.name = name;
            this.directory = directory;
        }

        @Override public String name() { return name; }
        @Override public boolean isDirectory() { return directory; }

        @Override
        public List<GishDataImporter.Entry> children() throws IOException {
            Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
            String[] columns = {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
            };
            List<GishDataImporter.Entry> children = new ArrayList<>();
            try (Cursor cursor = resolver.query(childrenUri, columns, null, null, null)) {
                if (cursor == null) {
                    throw new IOException("Cannot read the selected folder");
                }
                while (cursor.moveToNext()) {
                    String childId = cursor.getString(0);
                    String childName = cursor.getString(1);
                    String mimeType = cursor.getString(2);
                    if (childId == null || mimeType == null) {
                        throw new IOException("The file provider returned incomplete information");
                    }
                    children.add(new DocumentEntry(resolver, tree, childId, childName,
                            DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)));
                }
            }
            return children;
        }

        @Override
        public InputStream open() throws IOException {
            return resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id));
        }
    }
}
