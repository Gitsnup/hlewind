/* HLEWind - window manager, window chrome, input, message queue, dialogs.
 *
 * Windows 3.1 look: teal desktop, grey frames, blue caption bar. The guest
 * paints the client rectangle itself through GDI; this file draws the frame.
 */
#include "hlew_int.h"
#include <stdlib.h>
#include <string.h>

#define FRAME_W 3
#define CAPTION_H 18

#define COL_DESKTOP 0x008080u
#define COL_FRAME   0xC0C0C0u
#define COL_DARK    0x808080u
#define COL_TITLE_A 0x000080u
#define COL_TITLE_I 0x808080u
#define COL_TITLE_TX 0xFFFFFFu

typedef struct {
    char name[32];
    uint16_t seg, off;
    uint32_t bg;
} WinClass;

static WinClass classes[8];
static int nclasses;

static int ci_equal(const char *a, const char *b) {
    while (*a && *b) {
        int ca = (*a >= 'A' && *a <= 'Z') ? *a + 32 : *a;
        int cb = (*b >= 'A' && *b <= 'Z') ? *b + 32 : *b;
        if (ca != cb) return 0;
        a++; b++;
    }
    return *a == *b;
}

/* ------------------------------------------------------- screen primitives */

static void px(Hlew *h, int x, int y, uint32_t c) {
    if (x < 0 || y < 0 || x >= h->screen_w || y >= h->screen_h) return;
    h->fb[y * h->screen_w + x] = c | 0xFF000000u;
    h->dirty = 1;
}
static void fill(Hlew *h, int x0, int y0, int x1, int y1, uint32_t c) {
    int x, y;
    if (x0 > x1) { int t = x0; x0 = x1; x1 = t; }
    if (y0 > y1) { int t = y0; y0 = y1; y1 = t; }
    if (x0 < 0) x0 = 0;
    if (y0 < 0) y0 = 0;
    if (x1 > h->screen_w) x1 = h->screen_w;
    if (y1 > h->screen_h) y1 = h->screen_h;
    c |= 0xFF000000u;
    for (y = y0; y < y1; y++) {
        uint32_t *row = &h->fb[y * h->screen_w];
        for (x = x0; x < x1; x++) row[x] = c;
    }
    h->dirty = 1;
}
static void hline(Hlew *h, int x0, int x1, int y, uint32_t c) { fill(h, x0, y, x1 + 1, y + 1, c); }
static void vline(Hlew *h, int x, int y0, int y1, uint32_t c) { fill(h, x, y0, x + 1, y1 + 1, c); }

static void text_raw(Hlew *h, int x, int y, const char *s, uint32_t color, int bold) {
    const unsigned char *font = bold ? hlew_font8x16_bold : hlew_font8x16;
    for (; *s; s++, x += 8) {
        const unsigned char *g;
        int row, col;
        int ch = (unsigned char)*s;
        if (ch < 32 || ch > 127) ch = 63;
        g = font + (ch - 32) * 16;
        for (row = 0; row < 16; row++) {
            unsigned char bits = g[row];
            for (col = 0; col < 8; col++)
                if (bits & (0x80 >> col)) px(h, x + col, y + row, color);
        }
    }
}
static int text_w(const char *s, int bold) {
    int n = 0;
    (void)bold;
    while (*s++) n++;
    return n * 8;
}

static void rect3d(Hlew *h, int x0, int y0, int x1, int y1) {
    fill(h, x0, y0, x1, y1, COL_FRAME);
    hline(h, x0, x1 - 1, y0, 0xFFFFFFu);
    vline(h, x0, y0, y1 - 1, 0xFFFFFFu);
    hline(h, x0, x1 - 1, y1 - 1, 0x404040u);
    vline(h, x1 - 1, y0, y1 - 1, 0x404040u);
}

/* ---------------------------------------------------------------- classes */

void ui_init(Hlew *h) {
    int i;
    for (i = 0; i < h->screen_w * h->screen_h; i++) h->fb[i] = COL_DESKTOP | 0xFF000000u;
    h->dirty = 1;
    h->nwin = 0;
    nclasses = 0;
}

Hwnd *ui_find(Hlew *h, uint16_t hwnd) {
    int i;
    for (i = 0; i < h->nwin; i++) if (h->win[i].hwnd == hwnd) return &h->win[i];
    return NULL;
}

int ui_register_class(Hlew *h, const char *name, uint16_t seg, uint16_t off, uint32_t bg) {
    (void)h;
    if (nclasses >= 8) return 0;
    strncpy(classes[nclasses].name, name, sizeof(classes[0].name) - 1);
    classes[nclasses].seg = seg;
    classes[nclasses].off = off;
    classes[nclasses].bg = bg;
    nclasses++;
    return 1;
}

int ui_find_class(Hlew *h, const char *name, uint16_t *seg, uint16_t *off) {
    int i;
    (void)h;
    for (i = nclasses - 1; i >= 0; i--) {
        if (ci_equal(classes[i].name, name)) {
            *seg = classes[i].seg;
            *off = classes[i].off;
            return 1;
        }
    }
    if (ci_equal(name, "STATIC") || ci_equal(name, "BUTTON") ||
        ci_equal(name, "EDIT") || ci_equal(name, "LISTBOX")) {
        *seg = 0;
        *off = 0;
        return 1;
    }
    return 0;
}

uint32_t ui_class_bg(Hlew *h, const char *name) {
    int i;
    (void)h;
    for (i = nclasses - 1; i >= 0; i--)
        if (ci_equal(classes[i].name, name)) return classes[i].bg;
    return 0xFFFFFFu;
}

static void frame_metrics(Hlew *h, Hwnd *w) {
    int cx = w->cx, cy = w->cy;
    uint32_t st = w->style;
    int border = (st & 0x00C00000u) ? FRAME_W : ((st & 0x00800000u) ? 1 : 0);
    int cap = (st & 0x00C00000u) ? CAPTION_H : 0;
    (void)h;
    if (cx < 16) cx = 16;
    if (cy < 16) cy = 16;
    w->client.left = (int16_t)(w->x + border);
    w->client.top = (int16_t)(w->y + cap);
    w->client.right = (int16_t)(w->x + cx - border);
    w->client.bottom = (int16_t)(w->y + cy - border);
}

uint16_t ui_create_window(Hlew *h, uint16_t parent, const char *cls, const char *title,
                          int x, int y, int cx, int cy, uint32_t style, uint16_t menu) {
    Hwnd *w;
    uint16_t seg = 0, off = 0;
    if (h->nwin >= 16) return 0;
    w = &h->win[h->nwin];
    memset(w, 0, sizeof(*w));
    w->hwnd = h->next_hwnd;
    h->next_hwnd = (uint16_t)(h->next_hwnd + 4);
    w->parent = parent;
    w->x = (int16_t)x;
    w->y = (int16_t)y;
    w->cx = (int16_t)cx;
    w->cy = (int16_t)cy;
    w->style = style;
    w->menu = menu;
    w->bg = ui_class_bg(h, cls);
    w->needs_bg = 1;
    h->clear_desktop = 1;
    strncpy(w->title, title ? title : "", sizeof(w->title) - 1);
    if (!ui_find_class(h, cls, &seg, &off)) { seg = 0; off = 0; }
    w->wndproc_seg = seg;
    w->wndproc_off = off;
    frame_metrics(h, w);
    h->nwin++;
    return w->hwnd;
}

void ui_set_wndproc(Hlew *h, uint16_t hwnd, uint16_t seg, uint16_t off) {
    Hwnd *w = ui_find(h, hwnd);
    if (w) { w->wndproc_seg = seg; w->wndproc_off = off; }
}

/* ------------------------------------------------------------------ queue */

void ui_post(Hlew *h, uint16_t hwnd, uint16_t msg, uint16_t wp, int32_t lp) {
    int next = (h->qtail + 1) % 64;
    if (next == h->qhead) return;
    h->queue[h->qtail].hwnd = hwnd;
    h->queue[h->qtail].message = msg;
    h->queue[h->qtail].wparam = wp;
    h->queue[h->qtail].lparam = lp;
    h->queue[h->qtail].time = h->clock_ms;
    h->qtail = next;
    h->state = 1;
}

int ui_next_msg(Hlew *h, Msg *m) {
    if (h->qhead == h->qtail) return 0;
    *m = h->queue[h->qhead];
    h->qhead = (h->qhead + 1) % 64;
    return 1;
}

int ui_peek_msg(Hlew *h, uint16_t hwnd, uint16_t min, uint16_t max, Msg *m, int *index) {
    int i = h->qhead;
    while (i != h->qtail) {
        Msg *q = &h->queue[i];
        int ok = 1;
        if (hwnd && q->hwnd != hwnd) ok = 0;
        if (min && max && !(q->message >= min && q->message <= max)) ok = 0;
        if (ok) {
            *m = *q;
            if (index) *index = i;
            return 1;
        }
        i = (i + 1) % 64;
    }
    return 0;
}

void ui_remove_msg(Hlew *h, int index) {
    int i = index;
    while (i != h->qtail) {
        int n = (i + 1) % 64;
        if (n == h->qtail) break;
        h->queue[i] = h->queue[n];
        i = n;
    }
    if (h->qtail != h->qhead) h->qtail = (h->qtail + 63) % 64;
}

void ui_invalidate(Hlew *h, uint16_t hwnd) {
    Hwnd *w = ui_find(h, hwnd);
    if (!w || !w->visible) return;
    w->dirty = 1;
    ui_post(h, hwnd, 0x000F, 0, 0);
}

/* -------------------------------------------------------------------- DCs */

uint16_t ui_get_dc(Hlew *h, uint16_t hwnd) {
    Hwnd *w = ui_find(h, hwnd);
    int i;
    Dc *dc;
    if (!w) return 0;
    for (i = 0; i < 8; i++) {
        if (!h->dc[i].used) {
            dc = &h->dc[i];
            memset(dc, 0, sizeof(*dc));
            dc->used = 1;
            dc->hdc = h->next_hdc++;
            dc->hwnd = hwnd;
            dc->ox = w->client.left;
            dc->oy = w->client.top;
            dc->clip.left = w->client.left;
            dc->clip.top = w->client.top;
            dc->clip.right = w->client.right;
            dc->clip.bottom = w->client.bottom;
            dc->text_color = 0x00000000u;
            dc->bk_color = 0x00FFFFFFu;
            dc->bk_mode = 2;
            dc->brush = 0x3000;
            dc->brush_color = 0xFFFFFFu;
            dc->pen = 0x3100;
            dc->pen_color = 0x000000u;
            return dc->hdc;
        }
    }
    return 0;
}

void ui_release_dc(Hlew *h, uint16_t hdc) {
    int i;
    for (i = 0; i < 8; i++) if (h->dc[i].used && h->dc[i].hdc == hdc) h->dc[i].used = 0;
}

Dc *ui_dc(Hlew *h, uint16_t hdc) {
    int i;
    for (i = 0; i < 8; i++) if (h->dc[i].used && h->dc[i].hdc == hdc) return &h->dc[i];
    return NULL;
}

/* ----------------------------------------------------------------- chrome */

static void draw_frame(Hlew *h, Hwnd *w) {
    int x = w->x, y = w->y, cx = w->cx, cy = w->cy;
    int i;
    for (i = 0; i < FRAME_W; i++) {
        hline(h, x + i, x + cx - 1 - i, y + i, i == 0 ? 0x000000u : COL_FRAME);
        hline(h, x + i, x + cx - 1 - i, y + cy - 1 - i, i == 0 ? 0x000000u : COL_FRAME);
        vline(h, x + i, y + i, y + cy - 1 - i, i == 0 ? 0x000000u : COL_FRAME);
        vline(h, x + cx - 1 - i, y + i, y + cy - 1 - i, i == 0 ? 0x000000u : COL_FRAME);
    }
}

static void draw_caption(Hlew *h, Hwnd *w, int active) {
    int x = w->x, y = w->y, cx = w->cx;
    uint32_t bar = active ? COL_TITLE_A : COL_TITLE_I;
    const char *t = w->title[0] ? w->title : h->title;
    int tw, tx, ty;

    draw_frame(h, w);
    fill(h, x + FRAME_W, y + FRAME_W, x + cx - FRAME_W, y + FRAME_W + CAPTION_H - 4, bar);
    /* system menu box */
    fill(h, x + FRAME_W + 1, y + FRAME_W + 1, x + FRAME_W + 15, y + FRAME_W + CAPTION_H - 5, COL_FRAME);
    hline(h, x + FRAME_W + 4, x + FRAME_W + 11, y + FRAME_W + 7, 0x000000u);
    tw = text_w(t, 1);
    tx = x + (cx - tw) / 2;
    if (tx < x + FRAME_W + 18) tx = x + FRAME_W + 18;
    ty = y + FRAME_W + 1;
    text_raw(h, tx, ty, t, COL_TITLE_TX, 1);
}

void draw_controls(Hlew *h, Hwnd *w) {
    int i;
    for (i = 0; i < h->nctl; i++) {
        Control *c = &h->ctl[i];
        int x, y;
        if (!c->visible || c->parent != w->hwnd) continue;
        x = w->x + c->x;
        y = w->y + c->y;
        if (c->cls == 2) {
            rect3d(h, x, y, x + c->cx, y + c->cy);
            fill(h, x + 2, y + 2, x + c->cx - 2, y + c->cy - 2, COL_FRAME);
            text_raw(h, x + (c->cx - text_w(c->text, 0)) / 2, y + (c->cy - 16) / 2,
                     c->text, 0x000000u, 0);
        } else {
            text_raw(h, x, y, c->text, 0x000000u, 0);
        }
    }
}

void ui_compose(Hlew *h) {
    int i;
    { int k; for (k = 0; k < h->nwin; k++)
        win16_log(h, "compose win %04x vis=%d rect=%d,%d %dx%d style=%08lx", h->win[k].hwnd,
                  h->win[k].visible, h->win[k].x, h->win[k].y, h->win[k].cx, h->win[k].cy,
                  (unsigned long)h->win[k].style); }
    /* The client area belongs to the program: it paints there through a device
     * context that shares the framebuffer. So the desktop is only cleared when
     * the window layout changes, and the client is only erased once per show. */
    if (h->clear_desktop) {
        fill(h, 0, 0, h->screen_w, h->screen_h, COL_DESKTOP);
        h->clear_desktop = 0;
        /* Clearing the desktop also erases the client areas, so put the class
         * background back. The program paints on top from its WM_PAINT. */
        for (i = 0; i < h->nwin; i++) {
            Hwnd *w = &h->win[i];
            if (!w->visible) continue;
            fill(h, w->client.left, w->client.top, w->client.right, w->client.bottom, w->bg);
        }
    }
    for (i = 0; i < h->nwin; i++) {
        Hwnd *w = &h->win[i];
        if (!w->visible) continue;
        if (w->is_dialog) {
            rect3d(h, w->x, w->y, w->x + w->cx, w->y + w->cy);
            fill(h, w->x + 2, w->y + 2, w->x + w->cx - 2, w->y + 2 + CAPTION_H, COL_TITLE_A);
            text_raw(h, w->x + 6, w->y + 3, w->title, COL_TITLE_TX, 1);
            fill(h, w->x + 4, w->y + CAPTION_H + 4, w->x + w->cx - 4, w->y + w->cy - 4, COL_FRAME);
            draw_controls(h, w);
        } else if (w->style & 0x00C00000u) {
            draw_caption(h, w, h->hwnd_active == w->hwnd || h->nwin == 1);
        } else if (w->style & 0x00800000u) {
            draw_frame(h, w);
        }
    }
    if (h->mbox_active) {
        int x = h->mbox_x, y = h->mbox_y, cx = h->mbox_w, cy = h->mbox_h;
        rect3d(h, x, y, x + cx, y + cy);
        fill(h, x, y, x + cx, y + CAPTION_H, COL_TITLE_A);
        text_raw(h, x + 6, y + 2, "HLEWind", COL_TITLE_TX, 1);
    }
    h->dirty = 1;
}

/* -------------------------------------------------------------- hit tests */

Hwnd *ui_window_at(Hlew *h, int x, int y, int *cx, int *cy) {
    int i;
    for (i = h->nwin - 1; i >= 0; i--) {
        Hwnd *w = &h->win[i];
        if (!w->visible) continue;
        if (x >= w->x && x < w->x + w->cx && y >= w->y && y < w->y + w->cy) {
            *cx = x - w->client.left;
            *cy = y - w->client.top;
            return w;
        }
    }
    return NULL;
}

/* ------------------------------------------------------------------ input */

void hlew_mouse(Hlew *h, int x, int y, int buttons) {
    int cx = 0, cy = 0;
    Hwnd *w;
    uint16_t target;
    int32_t lp;

    if (!h) return;
    h->mouse_x = x;
    h->mouse_y = y;

    if (h->mbox_active) {
        if (h->mouse_btn != buttons && !(buttons & 1)) {
            /* released: accept */
        }
        h->mouse_btn = buttons;
        h->state = 1;
        return;
    }

    w = ui_window_at(h, x, y, &cx, &cy);
    target = h->hwnd_capture ? h->hwnd_capture : (w ? w->hwnd : 0);
    if (target) {
        Hwnd *tw = ui_find(h, target);
        if (tw) { cx = x - tw->client.left; cy = y - tw->client.top; }
    }
    lp = (int32_t)((uint32_t)(uint16_t)cx | ((uint32_t)(uint16_t)cy << 16));

    if (h->mouse_btn != buttons) {
        int changed = h->mouse_btn ^ buttons;
        if (changed & 1) {
            if (buttons & 1) {
                ui_post(h, target, 0x0201, 1, lp);
                h->hwnd_active = target;
            } else {
                ui_post(h, target, 0x0202, 0, lp);
            }
        }
        if (changed & 2) {
            if (buttons & 2) ui_post(h, target, 0x0204, 2, lp);
            else ui_post(h, target, 0x0205, 0, lp);
        }
        h->mouse_btn = buttons;
    } else if (buttons & 1) {
        ui_post(h, target, 0x0200, 1, lp);
    } else if (w) {
        h->mouse_btn_prev = w->hwnd;
        ui_post(h, w->hwnd, 0x0200, 0, lp);
    }

    if ((buttons & 1) && w && w->is_dialog) {
        int i;
        for (i = 0; i < h->nctl; i++) {
            Control *c = &h->ctl[i];
            int px = w->x + c->x, py = w->y + c->y;
            if (c->parent == w->hwnd && x >= px && x < px + c->cx &&
                y >= py && y < py + c->cy && c->cls == 2) {
                ui_post(h, w->hwnd, 0x0111, c->id, 0);
                break;
            }
        }
    }
}

void hlew_key(Hlew *h, int vk, int down) {
    uint16_t target;
    if (!h) return;
    target = h->hwnd_active;
    if (!target) return;
    ui_post(h, target, down ? 0x0100 : 0x0101, (uint16_t)vk, down ? 1 : 0xC0000001);
}

void hlew_char(Hlew *h, int ch) {
    uint16_t target;
    if (!h) return;
    target = h->hwnd_active;
    if (!target) return;
    ui_post(h, target, 0x0102, (uint16_t)ch, 1);
}

/* --------------------------------------------------------------- controls */

void ui_add_control(Hlew *h, uint16_t parent, int cls, int x, int y, int cx, int cy,
                    uint16_t id, const char *text) {
    Control *c;
    if (h->nctl >= 16) return;
    c = &h->ctl[h->nctl++];
    memset(c, 0, sizeof(*c));
    c->id = id;
    c->parent = parent;
    c->x = (int16_t)x;
    c->y = (int16_t)y;
    c->cx = (int16_t)cx;
    c->cy = (int16_t)cy;
    c->cls = cls;
    c->visible = 1;
    strncpy(c->text, text ? text : "", sizeof(c->text) - 1);
}

/* ----------------------------------------------------------------- dialogs */

void ui_show_message(Hlew *h, const char *text, const char *caption) {
    int w = 320, hh = 120;
    int x = (h->screen_w - w) / 2, y = (h->screen_h - hh) / 2;
    h->mbox_x = x; h->mbox_y = y; h->mbox_w = w; h->mbox_h = hh;
    h->mbox_active = 1;
    ui_compose(h);
    rect3d(h, x, y, x + w, y + hh);
    fill(h, x, y, x + w, y + CAPTION_H, COL_TITLE_A);
    text_raw(h, x + 6, y + 2, caption, COL_TITLE_TX, 1);
    fill(h, x + 4, y + CAPTION_H + 4, x + w - 4, y + hh - 4, COL_FRAME);
    text_raw(h, x + 16, y + 40, text, 0x000000u, 0);
    rect3d(h, x + w / 2 - 30, y + hh - 34, x + w / 2 + 30, y + hh - 10);
    text_raw(h, x + w / 2 - 12, y + hh - 30, "OK", 0x000000u, 0);
}

void ui_close_message(Hlew *h) {
    h->mbox_active = 0;
    ui_compose(h);
}

/* Minimal DLGTEMPLATE reader: style, cdit, x, y, cx, cy then items. */
static uint16_t rdw(Hlew *h, uint16_t seg, uint16_t *off) {
    uint16_t v = mem_r16(h, seg, *off);
    *off = (uint16_t)(*off + 2);
    return v;
}
static void rdstr(Hlew *h, uint16_t seg, uint16_t *off, char *buf, int cap) {
    int i = 0;
    for (;;) {
        uint8_t c = mem_r8(h, seg, *off);
        *off = (uint16_t)(*off + 1);
        if (!c) break;
        if (i < cap - 1) buf[i++] = (char)c;
    }
    buf[i] = 0;
}

static int dlg_dispatch(Hlew *h, Msg *m) {
    int16_t a[5];
    a[0] = (int16_t)m->hwnd;
    a[1] = (int16_t)m->message;
    a[2] = (int16_t)m->wparam;
    a[3] = (int16_t)((uint32_t)m->lparam >> 16);
    a[4] = (int16_t)((uint32_t)m->lparam & 0xFFFF);
    return (int)call_guest(h, h->dlg_proc_seg, h->dlg_proc_off, 10, a);
}

int ui_dialog_run(Hlew *h, uint16_t inst, uint16_t tseg, uint16_t toff,
                  uint16_t parent, uint16_t pseg, uint16_t poff) {
    Hwnd *w;
    int i, nctl;
    uint16_t off = toff;
    uint32_t style;
    int x, y, cx, cy;
    char cls[32], title[128];

    if (!h->dlg_active) {
        style = (uint32_t)rdw(h, tseg, &off);
        style |= (uint32_t)rdw(h, tseg, &off) << 16;
        nctl = mem_r8(h, tseg, off); off++;
        x = (int16_t)rdw(h, tseg, &off);
        y = (int16_t)rdw(h, tseg, &off);
        cx = (int16_t)rdw(h, tseg, &off);
        cy = (int16_t)rdw(h, tseg, &off);
        /* dialog units -> pixels */
        x = x * 2; y = y * 2; cx = cx * 2; cy = cy * 2;
        if (cx <= 0 || cy <= 0) { cx = 200; cy = 120; }
        h->dlg_hwnd = ui_create_window(h, parent, "DIALOG", "Dialog",
                                       (h->screen_w - cx) / 2, (h->screen_h - cy) / 2,
                                       cx, cy, 0, 0);
        w = ui_find(h, h->dlg_hwnd);
        if (!w) { h->dlg_active = 0; return 0; }
        w->is_dialog = 1;
        w->visible = 1;
        w->wndproc_seg = pseg;
        w->wndproc_off = poff;
        h->dlg_proc_seg = pseg;
        h->dlg_proc_off = poff;
        h->dlg_active = 1;
        h->dlg_done = 0;
        h->dlg_result = 0;
        (void)inst;
        h->nctl = 0;
        for (i = 0; i < nctl && i < 12; i++) {
            uint32_t istyle = (uint32_t)rdw(h, tseg, &off);
            int ix, iy, icx, icy, id, ctype;
            istyle |= (uint32_t)rdw(h, tseg, &off) << 16;
            ix = (int16_t)rdw(h, tseg, &off);
            iy = (int16_t)rdw(h, tseg, &off);
            icx = (int16_t)rdw(h, tseg, &off);
            icy = (int16_t)rdw(h, tseg, &off);
            id = (int16_t)rdw(h, tseg, &off);
            if (mem_r16(h, tseg, off) == 0xFFFF) {
                off += 2;
                ctype = (int16_t)rdw(h, tseg, &off);
                ctype = (ctype == 0x0080) ? 2 : 1;
                cls[0] = 0;
            } else {
                rdstr(h, tseg, &off, cls, sizeof(cls));
                ctype = (ci_equal(cls, "BUTTON") || ci_equal(cls, "button")) ? 2 : 1;
            }
            rdstr(h, tseg, &off, title, sizeof(title));
            off += 2; /* creation data length */
            ui_add_control(h, h->dlg_hwnd, ctype, ix * 2, iy * 2 + CAPTION_H + 4,
                           icx * 2, icy * 2, (uint16_t)id, title);
            (void)istyle;
        }
        ui_post(h, h->dlg_hwnd, 0x0110 /*WM_INITDIALOG*/, 0, 0);
        ui_compose(h);
    }

    /* dispatch messages for the dialog */
    for (i = 0; i < 32; i++) {
        Msg m;
        int idx = -1;
        if (!ui_peek_msg(h, 0, 0, 0, &m, &idx)) return -1;
        ui_remove_msg(h, idx);
        if (m.message == 0x0011) { /* WM_QUERYENDSESSION style close */
            h->dlg_done = 1;
            h->dlg_result = 2;
        }
        dlg_dispatch(h, &m);
        if (m.message == 0x0111 && m.wparam == 2) { h->dlg_done = 1; h->dlg_result = 2; }
        if (h->dlg_done) break;
    }
    if (h->dlg_done) {
        Hwnd *dw = ui_find(h, h->dlg_hwnd);
        if (dw) dw->visible = 0;
        h->dlg_active = 0;
        ui_compose(h);
        return h->dlg_result;
    }
    return -1;
}
