/* Placeholder core, used only while the real core (../../core) is missing.
 * It draws a test pattern so the app can be built and launched. */
#ifdef HLEW_STUB_BUILD

#include <stdlib.h>
#include <string.h>
#include "hlew.h"

struct Hlew {
    uint32_t fb[HLEW_SCREEN_W * HLEW_SCREEN_H];
    int dirty;
    int frames;
    int mouse_x, mouse_y, mouse_btn;
    char title[64];
};

Hlew *hlew_open(const uint8_t *image, size_t size)
{
    (void)image; (void)size;
    Hlew *h = (Hlew *)calloc(1, sizeof(Hlew));
    if (!h) return NULL;
    strcpy(h->title, "HLEWind stub core");
    for (int y = 0; y < HLEW_SCREEN_H; y++) {
        for (int x = 0; x < HLEW_SCREEN_W; x++) {
            int check = ((x / 16) + (y / 16)) & 1;
            uint32_t c = check ? 0xFF204060u : 0xFF3080A0u;
            if (x < 640 && y < 48) c = 0xFF101820u;
            h->fb[y * HLEW_SCREEN_W + x] = c;
        }
    }
    h->dirty = 1;
    return h;
}

void hlew_close(Hlew *h) { free(h); }

int hlew_run(Hlew *h, int max_steps)
{
    (void)max_steps;
    h->frames++;
    h->dirty = 1;
    return 0;
}

const uint32_t *hlew_screen(Hlew *h) { return h->fb; }
int hlew_screen_w(Hlew *h) { (void)h; return HLEW_SCREEN_W; }
int hlew_screen_h(Hlew *h) { (void)h; return HLEW_SCREEN_H; }

void hlew_mouse(Hlew *h, int x, int y, int buttons)
{
    h->mouse_x = x; h->mouse_y = y; h->mouse_btn = buttons;
    h->dirty = 1;
}

void hlew_key(Hlew *h, int vk, int down) { (void)h; (void)vk; (void)down; }
void hlew_char(Hlew *h, int ch) { (void)h; (void)ch; }
const char *hlew_log(Hlew *h) { (void)h; return "stub"; }
const char *hlew_title(Hlew *h) { return h->title; }

int hlew_take_dirty(Hlew *h)
{
    int d = h->dirty;
    h->dirty = 0;
    return d;
}

#endif /* HLEW_STUB_BUILD */
