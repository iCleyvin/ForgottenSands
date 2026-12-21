package com.fsrecomp.forgottensands;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The files of the disc, already taken out of it: in a ZIP, or in a folder of the phone. The disc's root is where
 * default.xex is (the player may give the folder above it). Plain Java (tested on the PC too).
 */
final class LooseFiles implements GameCopy {
    interface Opener { InputStream open() throws IOException; }

    /** A file of the copy: its path from where the player pointed, its size and how to read it. */
    static final class Item {
        final String path;
        final long size;
        final Opener opener;

        Item(String path, long size, Opener opener) { this.path = path; this.size = size; this.opener = opener; }
    }

    private static final int STEP = 1 << 20;
    /** How deep default.xex is looked for, under the folder the player gave. */
    private static final int MAX_DEPTH = 3;

    private final Map<String, Item> byPath = new HashMap<>(); // by the path on the disc, in lower case
    private final List<String> wantedPaths = new ArrayList<>(); // as on the disc
    private final Predicate<String> wanted;
    private final long total;

    LooseFiles(List<Item> items, Predicate<String> wanted) throws DiscException {
        String root = findRoot(items);
        if (root == null) throw new DiscException(DiscException.Problem.FOLDER_NOTHING);
        this.wanted = wanted;
        long t = 0;
        for (Item item : items) {
            if (!item.path.startsWith(root)) continue;
            String path = item.path.substring(root.length());
            if (!safe(path)) continue;
            byPath.put(path.toLowerCase(Locale.ROOT), item);
            if (wanted.test(path)) { wantedPaths.add(path); t += item.size; }
        }
        total = t;
    }

    /** The folder (ending in "/", or "") that holds default.xex nearest the top, or null. */
    static String findRoot(List<Item> items) {
        String best = null;
        for (Item item : items) {
            String lower = item.path.toLowerCase(Locale.ROOT);
            if (!(lower.equals(GameFiles.EXECUTABLE) || lower.endsWith("/" + GameFiles.EXECUTABLE))) continue;
            String root = item.path.substring(0, item.path.length() - GameFiles.EXECUTABLE.length());
            if (depth(root) <= MAX_DEPTH && (best == null || depth(root) < depth(best))) best = root;
        }
        return best;
    }

    private static int depth(String folder) {
        int n = 0;
        for (int i = 0; i < folder.length(); i++) if (folder.charAt(i) == '/') n++;
        return n;
    }

    /** No part of the path may leave the game folder. */
    private static boolean safe(String path) {
        for (String part : path.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.indexOf('\\') >= 0 || part.indexOf(':') >= 0) return false;
        return true;
    }

    @Override public long size() { return total; }

    @Override public void check() throws IOException {
        Item executable = byPath.get(GameFiles.EXECUTABLE);
        if (!GameFiles.SUPPORTED.equals(sha256(executable))) throw new DiscException(DiscException.Problem.OTHER_GAME);
        GameFiles.checkNeeded(wanted, path -> {
            Item item = byPath.get(path.toLowerCase(Locale.ROOT));
            return item == null ? -1 : item.size;
        });
    }

    private static String sha256(Item item) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) { // every Android and every Java has it
            throw new IllegalStateException(impossible);
        }
        byte[] b = new byte[STEP];
        try (InputStream in = open(item)) {
            for (int n; (n = in.read(b)) >= 0; ) digest.update(b, 0, n);
        } catch (DiscException e) {
            throw e;
        } catch (IOException e) {
            throw new DiscException(DiscException.Problem.READ_FAILED, DiscException.about(item.path, e));
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", x));
        return hex.toString();
    }

    @Override public void unpack(File to, Progress progress) throws IOException {
        long done = 0;
        byte[] b = new byte[STEP];
        for (String path : wantedPaths) {
            Item item = byPath.get(path.toLowerCase(Locale.ROOT));
            File target = new File(to, path), unfinished = new File(target.getPath() + IsoUnpacker.UNFINISHED);
            File folder = target.getParentFile();
            if (!folder.isDirectory() && !folder.mkdirs())
                throw new DiscException(DiscException.Problem.WRITE_FAILED, path + ": the folder " + folder + " could not be made");
            try {
                long copied = 0;
                try (InputStream in = open(item); FileOutputStream out = create(unfinished, path)) {
                    for (int n; (n = read(in, b, item)) >= 0; ) {
                        write(out, b, n, path);
                        copied += n; done += n;
                        if (progress != null) progress.update(done, total);
                    }
                }
                if (copied != item.size)
                    throw new DiscException(DiscException.Problem.WRONG_SIZE, path + ": " + copied + " / " + item.size);
                if (!unfinished.renameTo(target)) throw new DiscException(DiscException.Problem.WRITE_FAILED, path + ": rename failed");
            } finally {
                unfinished.delete(); // still there only if something failed
            }
        }
    }

    private static InputStream open(Item item) throws IOException {
        try {
            return item.opener.open();
        } catch (DiscException e) {
            throw e;
        } catch (IOException | SecurityException e) {
            throw new DiscException(DiscException.Problem.READ_FAILED, DiscException.about(item.path, e));
        }
    }

    private static FileOutputStream create(File file, String path) throws DiscException {
        try {
            return new FileOutputStream(file);
        } catch (java.io.FileNotFoundException e) {
            throw new DiscException(DiscException.Problem.WRITE_FAILED, DiscException.about(path, e));
        }
    }

    private static int read(InputStream in, byte[] b, Item item) throws IOException {
        try {
            return in.read(b);
        } catch (DiscException e) {
            throw e;
        } catch (IOException e) {
            throw new DiscException(DiscException.Problem.READ_FAILED, DiscException.about(item.path, e));
        }
    }

    private static void write(FileOutputStream out, byte[] b, int n, String path) throws IOException {
        try {
            out.write(b, 0, n);
        } catch (IOException e) {
            throw new DiscException(DiscException.Problem.WRITE_FAILED, DiscException.about(path, e));
        }
    }
}
