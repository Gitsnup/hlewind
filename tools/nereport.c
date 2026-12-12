/* nereport - standalone check of the DeskHLE NE loader.
 *
 * Usage: nereport path\to\APP.EXE
 * Prints what the loader decoded and the patched call sites, so the result
 * can be compared with ref/ne.py.
 */
#include "hlew_int.h"
#include <stdlib.h>

/* The loader asks the API registry to resolve imports; in this test there is
 * no registry, so every import resolves to "unknown". */
const WinApi *win16_lookup(const char *module, int ordinal) {
    (void)module;
    (void)ordinal;
    return NULL;
}

static uint32_t gaddr(uint16_t seg, uint16_t off) {
    return (((uint32_t)seg << 4) + off) & 0xFFFFF;
}

int main(int argc, char **argv) {
    FILE *f;
    long len;
    uint8_t *buf;
    Hlew *h;
    int i;

    if (argc < 2) {
        fprintf(stderr, "usage: %s APP.EXE\n", argv[0]);
        return 2;
    }
    f = fopen(argv[1], "rb");
    if (!f) {
        perror(argv[1]);
        return 2;
    }
    fseek(f, 0, SEEK_END);
    len = ftell(f);
    fseek(f, 0, SEEK_SET);
    if (len <= 0 || len > (1 << 24)) {
        fprintf(stderr, "bad size\n");
        return 2;
    }
    buf = (uint8_t *)malloc((size_t)len);
    if (!buf || fread(buf, 1, (size_t)len, f) != (size_t)len) {
        fprintf(stderr, "read failed\n");
        return 2;
    }
    fclose(f);

    h = (Hlew *)calloc(1, sizeof(Hlew));
    if (!h) return 2;
    if (!ne_load(h, buf, (size_t)len)) {
        fprintf(stderr, "ne_load failed\n");
        return 1;
    }

    printf("module   : %s\n", h->module_name);
    printf("segments : %d\n", h->m.nsegs);
    for (i = 0; i < h->m.nsegs; i++) {
        NeSeg *s = &h->m.seg[i];
        printf("  seg%d %-6s base=%04x len=%#06x alloc=%#06x flags=%#06x\n",
               i + 1, s->is_code ? "CODE" : "DATA", s->base, s->len, s->alloc,
               s->flags);
    }
    printf("entry    : %04x:%04x (sp=%04x ss=%04x ds=%04x)\n", h->m.entry_cs,
           h->m.entry_ip, h->sp, h->ss, h->ds);

    {
        int kernel = 0, gdi = 0, user = 0, other = 0;
        for (i = 0; i < h->m.nimports; i++) {
            const char *n = h->m.import_name[i];
            if (!strncmp(n, "KERNEL", 6)) kernel++;
            else if (!strncmp(n, "GDI", 3)) gdi++;
            else if (!strncmp(n, "USER", 4)) user++;
            else other++;
        }
        printf("imports  : %d (KERNEL %d, GDI %d, USER %d, other %d)\n",
               h->m.nimports, kernel, gdi, user, other);
    }

    printf("thunks:\n");
    for (i = 0; i < h->m.nimports; i++)
        printf("  %3d  %-24s %s\n", i, h->m.import_name[i],
               h->m.import[i] ? "bound" : "not in registry");

    {
        static const struct { const char *why; int off; int n; } spots[] = {
            { "import call site", 0x122B, 5 },
            { "entry stub init", 0x20D4, 5 },
            { "wndclass proc", 0x124F, 10 },
            { "dlg proc ptr", 0x1CC5, 12 },
        };
        size_t k;
        for (k = 0; k < sizeof(spots) / sizeof(spots[0]); k++) {
            uint32_t a = gaddr(h->m.seg[0].base, (uint16_t)spots[k].off);
            int b;
            printf("bytes @%#06x (%s):", spots[k].off, spots[k].why);
            for (b = 0; b < spots[k].n; b++) printf(" %02x", h->ram[a + b]);
            printf("\n");
        }
    }

    free(h);
    free(buf);
    return 0;
}
