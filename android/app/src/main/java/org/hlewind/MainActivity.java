package org.hlewind;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Launcher: import Windows 3.1 programs and start one. */
public class MainActivity extends Activity {

    private static final int REQ_EXE = 1;
    private static final int REQ_ZIP = 2;

    private LinearLayout list;
    private TextView empty;
    private int pad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pad = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 14,
                getResources().getDisplayMetrics()));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF15181C);

        TextView title = new TextView(this);
        title.setText("HLEWind");
        title.setTextColor(0xFFF2F2F2);
        title.setTextSize(26);
        title.setPadding(pad, pad, pad, 0);
        root.addView(title);

        TextView intro = new TextView(this);
        intro.setText("Windows 3.1 programs. Import a single .EXE, or a .ZIP and pick which program to run.");
        intro.setTextColor(0xFF9FB3C8);
        intro.setTextSize(15);
        intro.setPadding(pad, pad / 3, pad, pad);
        root.addView(intro);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setPadding(pad, 0, pad, pad);

        Button importExe = new Button(this);
        importExe.setText("Import EXE");
        importExe.setTextSize(16);
        importExe.setOnClickListener(v -> pick(REQ_EXE));
        buttons.addView(importExe, weight());

        Button importZip = new Button(this);
        importZip.setText("Import ZIP");
        importZip.setTextSize(16);
        importZip.setOnClickListener(v -> pick(REQ_ZIP));
        LinearLayout.LayoutParams zipParams = weight();
        zipParams.leftMargin = pad / 2;
        buttons.addView(importZip, zipParams);

        root.addView(buttons);

        TextView caption = new TextView(this);
        caption.setText("PROGRAMS");
        caption.setTextColor(0xFF7F8C99);
        caption.setTextSize(12);
        caption.setPadding(pad, 0, pad, pad / 3);
        root.addView(caption);

        empty = new TextView(this);
        empty.setText("Nothing imported yet.");
        empty.setTextColor(0xFF7F8C99);
        empty.setTextSize(15);
        empty.setPadding(pad, pad, pad, pad);
        root.addView(empty);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        empty.setVisibility(View.GONE);
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        List<Programs.Entry> entries = Programs.list(this);
        empty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        for (Programs.Entry e : entries) list.addView(row(e));
    }

    private View row(Programs.Entry e) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(pad, pad * 2 / 3, pad, pad * 2 / 3);
        box.setBackgroundColor(0xFF1D2127);
        box.setClickable(true);
        box.setFocusable(true);

        int iconSize = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 32,
                getResources().getDisplayMetrics()));
        Bitmap icon = ExecutableIcon.load(this, e, iconSize);
        if (icon != null) {
            ImageView picture = new ImageView(this);
            picture.setImageBitmap(icon);
            LinearLayout.LayoutParams ip =
                    new LinearLayout.LayoutParams(iconSize, iconSize);
            ip.rightMargin = Math.max(8, pad * 2 / 3);
            box.addView(picture, ip);
        }

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(this);
        name.setText(e.title());
        name.setTextColor(0xFFF2F2F2);
        name.setTextSize(19);
        column.addView(name);

        TextView info = new TextView(this);
        info.setText(String.format(Locale.US, "%s  •  %d files kept", e.exe, e.fileCount()));
        info.setTextColor(0xFF8FA3B8);
        info.setTextSize(13);
        column.addView(info);

        box.addView(column, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        box.setOnClickListener(v -> start(e));
        box.setOnLongClickListener(v -> {
            askDelete(e);
            return true;
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, Math.max(2, pad / 4));
        box.setLayoutParams(params);
        box.setMinimumHeight(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 60,
                getResources().getDisplayMetrics())));
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    private void start(Programs.Entry e) {
        Intent i = new Intent(this, EmulatorActivity.class);
        i.putExtra(EmulatorActivity.EXTRA_DIR, e.dir.getAbsolutePath());
        i.putExtra(EmulatorActivity.EXTRA_EXE, e.exe);
        startActivity(i);
    }

    private void askDelete(Programs.Entry e) {
        new AlertDialog.Builder(this)
                .setTitle("Delete " + e.title() + "?")
                .setMessage("The program and its files are removed from the app.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    Programs.delete(e);
                    refresh();
                })
                .show();
    }

    private void pick(int what) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, what);
        } catch (RuntimeException ex) {
            toast("no file picker on this device");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        String name = Programs.displayName(this, uri);
        toast("importing " + name + "...");
        if (requestCode == REQ_EXE) importExe(uri, name);
        else if (requestCode == REQ_ZIP) importZip(uri, name);
    }

    private void importExe(Uri uri, String name) {
        new Thread(() -> {
            String message;
            try {
                Programs.Entry e = Programs.importExe(this, uri, name);
                message = e.title() + " imported";
            } catch (Exception ex) {
                message = "import failed: " + ex.getMessage();
            }
            final String text = message;
            runOnUiThread(() -> {
                toast(text);
                refresh();
            });
        }, "hlewind-import").start();
    }

    private void importZip(Uri uri, String name) {
        if (!name.toLowerCase(Locale.US).endsWith(".zip")) {
            toast("choose a .zip file");
            return;
        }
        new Thread(() -> {
            File dir = new File(Programs.root(this), "p" + System.currentTimeMillis());
            dir.mkdirs();
            List<String> exes;
            try {
                exes = Programs.extractZip(this, uri, dir);
            } catch (Exception ex) {
                runOnUiThread(() -> toast("extract failed: " + ex.getMessage()));
                return;
            }
            runOnUiThread(() -> chooseExe(dir, exes));
        }, "hlewind-unzip").start();
    }

    private void chooseExe(File dir, List<String> exes) {
        if (exes.isEmpty()) {
            toast("no .exe found in the zip");
            new AlertDialog.Builder(this)
                    .setTitle("No .EXE in this ZIP")
                    .setMessage("The archive was extracted but holds no executable. Delete it?")
                    .setNegativeButton("Keep files", null)
                    .setPositiveButton("Delete", (d, w) -> {
                        deleteQuietly(dir);
                        refresh();
                    })
                    .show();
            return;
        }
        if (exes.size() == 1) {
            saveExe(dir, exes.get(0));
            return;
        }
        String[] names = exes.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Which program do you want to run?")
                .setItems(names, (d, which) -> saveExe(dir, names[which]))
                .setNegativeButton("Cancel", (d, w) -> {
                    deleteQuietly(dir);
                    refresh();
                })
                .show();
    }

    private void saveExe(File dir, String exe) {
        try {
            Programs.setExe(dir, exe);
            toast("imported " + new Programs.Entry(dir, exe).title());
        } catch (Exception ex) {
            toast("import failed: " + ex.getMessage());
            deleteQuietly(dir);
        }
        refresh();
    }

    private void deleteQuietly(File dir) {
        Programs.deleteFolder(dir);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
