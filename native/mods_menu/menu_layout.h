#ifndef A6000_MODS_MENU_LAYOUT_H
#define A6000_MODS_MENU_LAYOUT_H

#include <stdint.h>

#define MM_MENU_PAGE_KIDS_OFF 0x80u
#define MM_MENU_NODE_BYTES 0x28u
#define MM_MENU_BLOB_SIZE 0x160u

struct mm_menu_node {
    uint32_t vptr;
    uint32_t kids;
    uint32_t count;
    uint32_t props;
    uint32_t parent;
    uint32_t reserved[5];
};

struct mm_menu_property {
    uint32_t id;
    uint32_t type;
    uint32_t value;
};

struct mm_menu_property_list {
    uint32_t items;
    uint32_t count;
};

_Static_assert(sizeof(struct mm_menu_node) == MM_MENU_NODE_BYTES, "menu node must be 0x28 bytes");

static void mm_menu_put_u32(unsigned char *buffer, unsigned offset, uint32_t value)
{
    buffer[offset] = (unsigned char)value;
    buffer[offset + 1] = (unsigned char)(value >> 8);
    buffer[offset + 2] = (unsigned char)(value >> 16);
    buffer[offset + 3] = (unsigned char)(value >> 24);
}

static void mm_menu_make_node(unsigned char *blob, unsigned offset, uint32_t vptr,
                              uint32_t kids, uint32_t count, uint32_t props)
{
    mm_menu_put_u32(blob, offset, vptr);
    mm_menu_put_u32(blob, offset + 4, kids);
    mm_menu_put_u32(blob, offset + 8, count);
    mm_menu_put_u32(blob, offset + 12, props);
}

static void mm_menu_make_list(unsigned char *blob, unsigned descriptor,
                              uint32_t base, unsigned items, unsigned count)
{
    mm_menu_put_u32(blob, descriptor, base + items);
    mm_menu_put_u32(blob, descriptor + 4, count);
}

static void mm_menu_make_property(unsigned char *blob, unsigned offset,
                                  uint32_t id, uint32_t type, uint32_t value)
{
    mm_menu_put_u32(blob, offset, id);
    mm_menu_put_u32(blob, offset + 4, type);
    mm_menu_put_u32(blob, offset + 8, value);
}

static int mm_menu_build_nodes(unsigned char *blob, unsigned capacity, uint32_t base,
                               uint32_t vptr, uint32_t page_count,
                               const uint32_t *page_entries, unsigned *size)
{
    const unsigned row_desc = 0xa0, row_props = 0xa8;
    const unsigned off_desc = 0xd8, off_props = 0xe0;
    const unsigned logc3_desc = 0x11c, logc3_props = 0x124;
    if (page_count == 0 || page_count > 4 || capacity < MM_MENU_BLOB_SIZE)
        return 0;
    for (unsigned i = 0; i < capacity; i++)
        blob[i] = 0;
    mm_menu_make_node(blob, 0, vptr, base + 0x78, 2, base + row_desc);
    mm_menu_make_node(blob, MM_MENU_NODE_BYTES, vptr, 0, 0, base + off_desc);
    mm_menu_make_node(blob, MM_MENU_NODE_BYTES * 2, vptr, 0, 0, base + logc3_desc);
    mm_menu_put_u32(blob, 0x78, base + MM_MENU_NODE_BYTES);
    mm_menu_put_u32(blob, 0x7c, base + MM_MENU_NODE_BYTES * 2);
    for (uint32_t i = 0; i < page_count; i++)
        mm_menu_put_u32(blob, MM_MENU_PAGE_KIDS_OFF + i * 4, page_entries[i]);
    mm_menu_put_u32(blob, MM_MENU_PAGE_KIDS_OFF + page_count * 4, base);

    mm_menu_make_list(blob, row_desc, base, row_props, 4);
    mm_menu_make_property(blob, row_props, 0, 0, 0x0204f18c);
    mm_menu_make_property(blob, row_props + 12, 0x0b, 1, 2);
    mm_menu_make_property(blob, row_props + 24, 0x0c, 1, 0);
    mm_menu_make_property(blob, row_props + 36, 0x0e, 1, 0xf1);
    mm_menu_make_list(blob, off_desc, base, off_props, 5);
    mm_menu_make_property(blob, off_props, 0, 0, 0x0204e109);
    mm_menu_make_property(blob, off_props + 12, 0x0b, 1, 0);
    mm_menu_make_property(blob, off_props + 24, 0x0c, 1, 2);
    mm_menu_make_property(blob, off_props + 36, 0x0f, 1, 1);
    mm_menu_make_property(blob, off_props + 48, 0x10, 1, 1);
    mm_menu_make_list(blob, logc3_desc, base, logc3_props, 5);
    mm_menu_make_property(blob, logc3_props, 0, 0, 0x0204f20b);
    mm_menu_make_property(blob, logc3_props + 12, 0x0b, 1, 0);
    mm_menu_make_property(blob, logc3_props + 24, 0x0c, 1, 2);
    mm_menu_make_property(blob, logc3_props + 36, 0x0f, 1, 0);
    mm_menu_make_property(blob, logc3_props + 48, 0x10, 1, 0);
    *size = MM_MENU_BLOB_SIZE;
    return 1;
}

#endif
