package org.deskhle;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The program store. Every imported program gets one folder under
 * files/programs/; the folder keeps the executable and every other file that
 * came with it, so a program can find its data next to itself.
 */
final class Programs {

    /** First line of this file, inside the program folder, names the executable.
     * The lines below it keep the options of the program. */
    static final String MANIFEST = "hlew.txt";

    /* Screen size choices. AUTO is the old behaviour: fit in portrait and
     * a little zoom in landscape. */
    static final int SCREEN_AUTO = 0;
    static final int SCREEN_FIT = 1;
    static final int SCREEN_LARGE = 2;

    static final class Entry {
        final File dir;
        final String exe;   /* path inside the folder, '/' separated */
        boolean keypad = true;          /* show the on-screen key pad */
        int screen = SCREEN_AUTO;       /* how big to draw the screen */

        Entry(File dir, String exe) {
            this.dir = dir;
            this.exe = exe;
        }

        String title() {
            String base = exe;
            int slash = base.lastIndexOf('/');
            if (slash >= 0) base = base.substring(slash + 1);
            int dot = base.lastIndexOf('.');
            if (dot > 0) base = base.substring(0, dot);
            return base;
        }

        File file() {
            return new File(dir, exe);
        }

        int fileCount() {
            return count(dir);
        }
    }

    private Programs() {}

    /* ------------------------------------------------------------- storage */

    static File root(Context c) {
        File d = new File(c.getFilesDir(), "programs");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    /** Zoom over "fit" for a screen size choice. 0 means auto. */
    static float zoom(int screen) {
        if (screen == SCREEN_FIT) return 1f;
        if (screen == SCREEN_LARGE) return 1.6f;
        return 0f;
    }

    private static int count(File dir) {
        File[] files = dir.listFiles();
        int n = 0;
        if (files == null) return 0;
        for (File f : files) n += f.isDirectory() ? count(f) : 1;
        return n;
    }

    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs == null) return out;
        Arrays.sort(dirs, (a, b) -> {
            long x = a.lastModified(), y = b.lastModified();
            return x == y ? 0 : (x < y ? 1 : -1);   /* newest first */
        });
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            Entry e = read(d);
            if (e != null) out.add(e);
        }
        return out;
    }

    static Entry read(File dir) {
        File manifest = new File(dir, MANIFEST);
        if (!manifest.isFile()) return null;
        Entry e = null;
        try (InputStream in = new FileInputStream(manifest)) {
            byte[] buf = new byte[1024];
            int n = in.read(buf);
            if (n > 0) {
                for (String line : new String(buf, 0, n, "UTF-8").split("\n")) {
                    line = line.trim();
                    if (line.isEmpty()) continue;
                    if (e == null) {
                        e = new Entry(dir, line);
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq <= 0) continue;
                    String key = line.substring(0, eq).trim();
                    String value = line.substring(eq + 1).trim();
                    if (key.equals("keypad")) {
                        e.keypad = !value.equals("0");
                    } else if (key.equals("screen")) {
                        try {
                            e.screen = Integer.parseInt(value);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            }
        } catch (IOException ignored) {
        }
        if (e == null || e.exe.isEmpty()) return null;
        if (!new File(dir, e.exe).isFile()) return null;
        return e;
    }

    /** Writes the executable name and the options of the program. */
    static void save(Entry e) throws IOException {
        String text = e.exe + "\nkeypad=" + (e.keypad ? "1" : "0") + "\nscreen=" + e.screen + "\n";
        try (OutputStream out = new FileOutputStream(new File(e.dir, MANIFEST))) {
            out.write(text.getBytes("UTF-8"));
        }
    }

    static void setExe(File dir, String exe) throws IOException {
        save(new Entry(dir, exe));
    }

    static void delete(Entry e) {
        deleteFolder(e.dir);
    }

    static void deleteFolder(File f) {
        File[] files = f.listFiles();
        if (files != null) for (File c : files) deleteFolder(c);
        f.delete();
    }

    private static File newDir(Context c) {
        File d = new File(root(c), "p" + System.currentTimeMillis());
        d.mkdirs();
        return d;
    }

    /* -------------------------------------------------------------- import */

    /** Reads the file name of a picked document. */
    static String displayName(Context c, Uri uri) {
        String name = null;
        try (Cursor cur = c.getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int col = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (col >= 0) name = cur.getString(col);
            }
        } catch (RuntimeException ignored) {
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "program.exe";
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        return name;
    }

    private static boolean isExe(String name) {
        return name.toLowerCase(Locale.US).endsWith(".exe");
    }

    private static boolean hasMzHeader(byte[] head) {
        return head.length >= 2 && head[0] == 'M' && head[1] == 'Z';
    }

    /** Imports one executable file. Throws when the file is not a Windows program. */
    static Entry importExe(Context c, Uri uri, String name) throws IOException {
        File dir = newDir(c);
        String exe = name.toLowerCase(Locale.US).endsWith(".exe") ? name : name + ".exe";
        byte[] head = new byte[2];
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("cannot open the file");
            BufferedInputStream bin = new BufferedInputStream(in);
            int n = 0;
            while (n < 2) {
                int r = bin.read(head, n, 2 - n);
                if (r <= 0) break;
                n += r;
            }
            if (!hasMzHeader(head)) {
                deleteFolder(dir);
                throw new IOException("not a Windows executable (no MZ header)");
            }
            try (OutputStream out = new FileOutputStream(new File(dir, exe))) {
                out.write(head, 0, n);   /* the header bytes are already read */
                copy(bin, out);
            }
        } catch (IOException e) {
            deleteFolder(dir);
            throw e;
        }
        setExe(dir, exe);
        return new Entry(dir, exe);
    }

    /**
     * Extracts a zip into a new folder and keeps every file. Returns the
     * executables found inside, as paths relative to the folder.
     */
    static List<String> extractZip(Context c, Uri uri, File dir) throws IOException {
        try (InputStream raw = c.getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("cannot open the file");
            return extractZip(dir, raw);
        } catch (IOException e) {
            deleteFolder(dir);
            throw e;
        }
    }

    /** Extracts a zip stream into dir and returns the executables inside it. */
    static List<String> extractZip(File dir, InputStream raw) throws IOException {
        List<String> exes = new ArrayList<>();
        ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw));
        ZipEntry e;
        while ((e = zin.getNextEntry()) != null) {
            String name = safeName(e.getName());
            if (name == null) {
                zin.closeEntry();
                continue;
            }
            File out = new File(dir, name);
            if (e.isDirectory()) {
                out.mkdirs();
            } else {
                ensureFolders(out);
                try (OutputStream os = new FileOutputStream(out)) {
                    copy(zin, os);
                }
                if (isExe(name)) exes.add(name);
            }
            zin.closeEntry();
        }
        return exes;
    }

    /* Some archives store a folder as a zero-length file. Replace it with a
     * real folder so the files below it can be written. */
    private static void ensureFolders(File file) {
        File parent = file.getParentFile();
        if (parent == null) return;
        for (File d = parent; d != null; d = d.getParentFile()) {
            if (d.isFile()) d.delete();
        }
        parent.mkdirs();
    }

    /** Rejects absolute paths and paths that climb out of the folder. */
    private static String safeName(String name) {
        if (name == null) return null;
        String p = name.replace('\\', '/');
        if (p.isEmpty()) return null;
        if (p.startsWith("/") || p.contains(":")) return null;
        String[] parts = p.split("/");
        for (String part : parts) if (part.equals("..")) return null;
        return p;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[32768];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }
}
