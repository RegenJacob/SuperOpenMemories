#include <assert.h>
#include <stdint.h>
#include "menu_layout.h"

static uint32_t word(const unsigned char *data, unsigned offset)
{
    return (uint32_t)data[offset] | ((uint32_t)data[offset + 1] << 8) |
           ((uint32_t)data[offset + 2] << 16) | ((uint32_t)data[offset + 3] << 24);
}

int main(void)
{
    unsigned char blob[MM_MENU_BLOB_SIZE];
    const uint32_t base = 0x21000000;
    const uint32_t vptr = 0x220018f2;
    const uint32_t entries[] = {0x11111111, 0x22222222, 0x33333333, 0x44444444};
    unsigned size = 0;
    assert(mm_menu_build_nodes(blob, sizeof(blob), base, vptr, 4, entries, &size));
    assert(size == MM_MENU_BLOB_SIZE);
    assert(word(blob, 0) == vptr);
    assert(word(blob, 4) == base + 0x78);
    assert(word(blob, 8) == 2);
    assert(word(blob, 12) == base + 0xa0);
    assert(word(blob, 0x28 + 12) == base + 0xd8);
    assert(word(blob, 0x50 + 12) == base + 0x11c);
    assert(word(blob, 0x78) == base + 0x28);
    assert(word(blob, 0x7c) == base + 0x50);
    for (unsigned i = 0; i < 4; i++)
        assert(word(blob, MM_MENU_PAGE_KIDS_OFF + i * 4) == entries[i]);
    assert(word(blob, MM_MENU_PAGE_KIDS_OFF + 16) == base);
    assert(word(blob, 0xa8 + 36) == 0x0e && word(blob, 0xa8 + 44) == 0xf1);
    assert(word(blob, 0xe0) == 0 && word(blob, 0xe0 + 8) == 0x0204e109);
    assert(word(blob, 0xe0 + 36) == 0x0f && word(blob, 0xe0 + 44) == 1);
    assert(word(blob, 0x124) == 0 && word(blob, 0x124 + 8) == 0x0204f20b);
    assert(word(blob, 0x124 + 36) == 0x0f && word(blob, 0x124 + 44) == 0);
    assert(!mm_menu_build_nodes(blob, sizeof(blob), base, vptr, 0, entries, &size));
    assert(!mm_menu_build_nodes(blob, sizeof(blob), base, vptr, 5, entries, &size));
    return 0;
}
