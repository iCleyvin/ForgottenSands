package com.fsrecomp.forgottensands;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * A folder the player chose with Android's folder picker, holding the files of the disc (taken out of it on a PC, or
 * copied from another app): its files, as LooseFiles reads them. Only a few levels deep, as the disc is.
 */
final class DocumentFolder {
    private static final int MAX_DEPTH = 6;
    /** More than a disc ever has: a folder with this many files is not the disc's (the whole storage, say). */
    private static final int MAX_FILES = 5000;
    private static final String[] COLUMNS = { Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE };

    private DocumentFolder() {}

    static List<LooseFiles.Item> files(ContentResolver resolver, Uri tree) throws IOException {
        List<LooseFiles.Item> out = new ArrayList<>();
        list(resolver, tree, DocumentsContract.getTreeDocumentId(tree), "", 0, out);
        return out;
    }

    private static void list(ContentResolver resolver, Uri tree, String id, String path, int depth, List<LooseFiles.Item> out) throws IOException {
        if (depth > MAX_DEPTH) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        List<String[]> folders = new ArrayList<>();
        try (Cursor c = resolver.query(children, COLUMNS, null, null, null)) {
            if (c == null) throw new IOException("Android gave no list of the folder " + (path.isEmpty() ? "chosen" : path));
            while (c.moveToNext()) {
                String child = c.getString(0), name = c.getString(1);
                if (name == null) continue;
                if (Document.MIME_TYPE_DIR.equals(c.getString(2))) { folders.add(new String[] { child, name }); continue; }
                if (out.size() >= MAX_FILES) return;
                Uri file = DocumentsContract.buildDocumentUriUsingTree(tree, child);
                long size = c.isNull(3) ? -1 : c.getLong(3);
                out.add(new LooseFiles.Item(path + name, size, () -> open(resolver, file)));
            }
        }
        for (String[] folder : folders) list(resolver, tree, folder[0], path + folder[1] + "/", depth + 1, out);
    }

    private static InputStream open(ContentResolver resolver, Uri file) throws IOException {
        ParcelFileDescriptor fd = resolver.openFileDescriptor(file, "r");
        if (fd == null) throw new FileNotFoundException("Android could not open it");
        return new ParcelFileDescriptor.AutoCloseInputStream(fd);
    }
}
