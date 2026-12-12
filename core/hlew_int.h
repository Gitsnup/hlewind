/* DeskHLE internal machine model, shared by the core .c files. */
#ifndef HLEW_INT_H
#define HLEW_INT_H

#include "hlew.h"
#include <stdint.h>
#include <string.h>
#include <stdio.h>

#define RAM_SIZE 0x100000

/* Segment addresses (paragraphs) in the 1 MiB real-mode space. */
#define SEG_GUEST_BASE 0x0100   /* first NE segment */
#define SEL_THUNK      0x00F0   /* API thunk segment: CS==SEL_THUNK -> host call */
#define SEL_CALLBACK   0x00F1   /* return address magic for host->guest calls */

typedef struct {
    char name[16];
    uint16_t base;      /* paragraph */
    uint16_t len;       /* bytes of image */
    uint16_t alloc;     /* bytes allocated */
    uint16_t flags;
    int is_code;
} NeSeg;

typedef struct {
    int16_t left, top, right, bottom;
} RECT16;

/* One entry of the NE resource table. */
typedef struct {
    uint16_t type;      /* RT_* value, the 0x8000 flag is removed */
    uint16_t off;       /* file offset of the data */
    uint16_t len;
    uint16_t flags;
    int name_is_id;
    uint16_t name_id;
    char name[24];
} NeRes;

/* A menu resource, flattened for drawing and hit testing. */
typedef struct {
    uint16_t id;
    uint16_t flags;     /* MF_* flags of the item */
    char text[48];
} MenuItem;

typedef struct {
    int used;
    int ntop;
    struct {
        char text[32];
        int first, count;
        int x, w;       /* bar geometry, screen space */
    } top[8];
    MenuItem item[96];
    int nitems;
} Menu;

typedef struct {
    uint16_t hwnd;
    uint16_t parent;
    int16_t x, y, cx, cy;
    RECT16 client;              /* screen-space client rect */
    uint32_t style;
    uint16_t menu;              /* HMENU, 0 when the window has no menu bar */
    Menu *menu_data;
    uint16_t wndproc_seg, wndproc_off;
    int visible;
    int dirty;
    int is_dialog;
    uint32_t bg;                /* class background colour */
    int needs_bg;               /* client must be erased before painting */
    char title[128];
} Hwnd;

typedef struct {
    uint16_t id;
    uint16_t parent;
    int16_t x, y, cx, cy;
    char text[128];
    int cls;        /* 1=static 2=button 3=edit 4=listbox */
    int visible;
} Control;

typedef struct {
    uint16_t hdc;
    int used;
    int active;
    uint16_t hwnd;
    int ox, oy;                 /* client origin in screen pixels */
    RECT16 clip;                /* screen space clip */
    uint32_t text_color, bk_color;
    int bk_mode;
    uint16_t pen, brush, font;
    uint32_t pen_color;
    uint32_t brush_color;
    int pat;            /* pattern bitmap index, 0 = solid */
    int bmp;            /* selected bitmap index+1, 0 = the screen */
    int cur_x, cur_y;
} Dc;

typedef struct {
    uint16_t hwnd;
    uint16_t message;
    uint16_t wparam;
    int32_t lparam;
    uint32_t time;
} Msg;

typedef struct {
    const char *name;
    int nargs;                  /* bytes of stack arguments */
    int (*fn)(Hlew *h, uint16_t *args);
} WinApi;

typedef struct {
    int w, h, bpp, stride, topdown;
    uint8_t *bits;
    uint32_t fg, bg;
} GdiBmp;

/* NE module. */
typedef struct {
    int nsegs;
    NeSeg seg[8];
    int nimports;
    const WinApi *import[192];
    int import_ord[192];
    int import_mod[192];
    char import_name[192][40];
    uint16_t entry_ip, entry_cs;
    int ne_version;
    int heap_size, stack_size;
    int autodata_seg;
} NeModule;

#define HLEW_CLASS_WORDS 8
#define HLEW_TIMERS 8

typedef struct {
    int used;
    uint16_t hwnd;
    int id;
    int elapse;
    uint32_t next;
} Timer;

struct Hlew {
    uint8_t ram[RAM_SIZE];
    /* cpu state */
    uint16_t ax, bx, cx, dx, si, di, bp, sp, ip, cs, ds, es, ss;
    uint8_t cf, pf, af, zf, sf, tf, if_, df, of;
    int seg_ovr;

    NeModule m;

    /* scheduler */
    int state;                  /* 0 idle, 1 runnable, 2 ended */
    long steps;
    uint16_t pending_thunk;
    int trace;
    uint32_t clock_ms;

    /* screen */
    int screen_w, screen_h;
    uint32_t fb[HLEW_SCREEN_W * HLEW_SCREEN_H];
    int dirty;
    int clear_desktop;          /* desktop must be repainted under the windows */

    /* window system */
    Hwnd win[16];
    int nwin;
    uint16_t next_hwnd;
    Control ctl[16];
    int nctl;
    Dc dc[8];
    uint16_t next_hdc;
    Msg queue[64];
    int qhead, qtail;
    char title[128];
    char module_name[16];

    /* input */
    int mouse_x, mouse_y, mouse_btn, mouse_btn_prev;
    uint16_t hwnd_active, hwnd_capture;

    /* GDI objects */
    uint32_t brush_color[16];
    uint32_t pen_color[16];
    int brush_used[16];
    int brush_pat[16];          /* 0 = solid, else bitmap index+1 */
    GdiBmp bmp[16];

    /* timers: a program may run several at once (Tetris uses two) */
    Timer timer[HLEW_TIMERS];

    /* class words (GetClassWord/SetClassWord), keyed by offset + 1 */
    int16_t class_word_off[HLEW_CLASS_WORDS];
    int16_t class_word_val[HLEW_CLASS_WORDS];

    /* message box / dialog */
    int mbox_active;
    int mbox_x, mbox_y, mbox_w, mbox_h;
    char mbox_text[400];
    char mbox_cap[64];
    int dlg_active;
    uint16_t dlg_hwnd;
    uint16_t dlg_proc_seg, dlg_proc_off;
    int16_t dlg_result;
    int dlg_done;

    /* module image and its resource table, kept for LoadString/LoadMenu */
    uint8_t *image;
    size_t image_size;
    uint16_t ne_off;
    NeRes res[64];
    int nres;

    /* menus */
    Menu menus[4];
    uint16_t menu_hwnd;         /* window whose menu popup is open */
    int menu_top;               /* open popup index, -1 = none */
    int menu_hover;             /* highlighted row in the open popup */
    int mbox_armed;             /* message box saw a press, waits for release */

    char logbuf[4096];
    int loglen;
};
