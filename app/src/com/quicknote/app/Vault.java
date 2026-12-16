package com.quicknote.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One-way copy of notes into a folder of an Obsidian vault.
 * A copy that was edited in Obsidian is never overwritten or deleted: later changes made here
 * go to a new file. Changed notes stay pending until pushed, so a failed push is retried.
 * Call only from the IO thread, except where noted.
 */
final class Vault {
    private static final String TAG = "QuickNote";
    private static final String TREE = "tree";
    private static final String VAULT_NAME = "vault_name";
    private static final String FOLDER_ID = "folder_id";
    private static final String FOLDER_NAME = "folder_name";
    private static final String PENDING = "pending";
    private static final String COPY = "copy:";
    private static final String HASH = "hash:";
    private static final int ACCESS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    static final class Folder {
        final String id;
        final String name;

        Folder(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private final ContentResolver resolver;
    private final SharedPreferences prefs;

    Vault(Context context) {
        resolver = context.getContentResolver();
        prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE);
    }

    // Settings. These getters are safe on any thread.

    boolean isConnected() {
        return prefs.contains(TREE);
    }

    String vaultName() {
        return prefs.getString(VAULT_NAME, "");
    }

    /** Path inside the vault; empty for the vault itself. */
    String folderName() {
        return prefs.getString(FOLDER_NAME, "");
    }

    private Uri tree() {
        return Uri.parse(prefs.getString(TREE, ""));
    }

    private Uri document(String id) {
        return DocumentsContract.buildDocumentUriUsingTree(tree(), id);
    }

    void connect(Uri tree) throws IOException {
        resolver.takePersistableUriPermission(tree, ACCESS);
        if (isConnected() && !tree.equals(tree())) disconnect();
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        String name = displayName(DocumentsContract.buildDocumentUriUsingTree(tree, rootId));
        if (name == null) throw new IOException("folder not available");
        prefs.edit().putString(TREE, tree.toString()).putString(VAULT_NAME, name)
                .putString(FOLDER_ID, rootId).putString(FOLDER_NAME, "").apply();
    }

    /** Stops pushing. Files already in the vault stay there. */
    void disconnect() {
        if (!isConnected()) return;
        Uri old = tree();
        prefs.edit().clear().apply();
        try {
            resolver.releasePersistableUriPermission(old, ACCESS);
        } catch (SecurityException e) {
            Log.w(TAG, "Access was already gone", e);
        }
    }

    Folder root() {
        return new Folder(DocumentsContract.getTreeDocumentId(tree()), vaultName());
    }

    void setFolder(String id, String path) {
        prefs.edit().putString(FOLDER_ID, id).putString(FOLDER_NAME, path).apply();
    }

    /** Folders directly inside the given one, hidden ones included, sorted by name. */
    List<Folder> foldersIn(String id) throws IOException {
        List<Folder> folders = new ArrayList<>();
        try (Cursor c = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree(), id),
                new String[] {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                        Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) throw new IOException("could not list folders");
            while (c.moveToNext()) {
                if (Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                    folders.add(new Folder(c.getString(0), c.getString(1)));
                }
            }
        }
        folders.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return folders;
    }

    // Pushing

    private Set<String> pending() {
        return new HashSet<>(prefs.getStringSet(PENDING, new HashSet<>()));
    }

    private void setPending(long id, boolean on) {
        Set<String> ids = pending();
        if (on ? ids.add(Long.toString(id)) : ids.remove(Long.toString(id))) {
            prefs.edit().putStringSet(PENDING, ids).apply();
        }
    }

    /** Notes that this note needs pushing. Cheap enough for every autosave. */
    void markChanged(long id) {
        if (isConnected()) setPending(id, true);
    }

    /** Pushes every changed note. Throws if the vault cannot be written; the rest stay pending. */
    void pushChanged(NoteStore store) throws IOException {
        if (!isConnected()) return;
        for (String entry : pending()) {
            long id = Long.parseLong(entry);
            NoteStore.Stored stored = store.load(id);
            if (stored != null) push(id, stored.note.name, stored.file.format());
            setPending(id, false);
        }
    }

    private void push(long id, String name, String text) throws IOException {
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        Uri copy = untouchedCopy(id);
        boolean created = copy == null;
        if (created) {
            // The provider adds a number if the name is taken.
            copy = DocumentsContract.createDocument(resolver,
                    document(prefs.getString(FOLDER_ID, "")), "text/markdown", name);
            if (copy == null) throw new IOException("could not create file in vault");
        }
        try (OutputStream out = resolver.openOutputStream(copy, "wt")) {
            if (out == null) throw new IOException("could not write to vault");
            out.write(content);
        } catch (IOException | RuntimeException e) {
            if (created) DocumentsContract.deleteDocument(resolver, copy);
            throw e;
        }
        prefs.edit().putString(COPY + id, copy.toString()).putString(HASH + id, hash(content)).apply();
    }

    /** Forgets the note and deletes its copy, unless that was edited in Obsidian. */
    void remove(long id) throws IOException {
        if (!isConnected()) return;
        setPending(id, false);
        Uri copy = untouchedCopy(id);
        if (copy != null && !DocumentsContract.deleteDocument(resolver, copy)) {
            throw new IOException("could not delete from vault");
        }
        prefs.edit().remove(COPY + id).remove(HASH + id).apply();
    }

    /** The file last pushed for this note, or null if there is none or it has changed since. */
    private Uri untouchedCopy(long id) throws IOException {
        String stored = prefs.getString(COPY + id, null);
        if (stored == null) return null;
        Uri copy = Uri.parse(stored);
        byte[] content;
        try {
            content = read(copy);
        } catch (FileNotFoundException | IllegalArgumentException | SecurityException e) {
            // Moved, renamed or deleted in Obsidian, unless the whole vault is unreachable.
            if (displayName(document(DocumentsContract.getTreeDocumentId(tree()))) == null) {
                throw new IOException("vault not available", e);
            }
            return null;
        }
        return hash(content).equals(prefs.getString(HASH + id, null)) ? copy : null;
    }

    private String displayName(Uri document) {
        try (Cursor c = resolver.query(document,
                new String[] {Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot reach " + document, e);
            return null;
        }
    }

    private byte[] read(Uri uri) throws IOException {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new FileNotFoundException(uri.toString());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private static String hash(byte[] content) {
        try {
            StringBuilder out = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(content)) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e); // every Android device has SHA-256
        }
    }
}
