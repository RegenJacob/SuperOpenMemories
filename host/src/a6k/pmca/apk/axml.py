"""Minimal reader for Android binary XML (compiled AndroidManifest.xml).

Only what the installer needs: element names with their attributes, in document order.
Replaces the unmaintained axmlparserpy.
"""
import struct

RES_STRING_POOL_TYPE = 0x0001
RES_XML_TYPE = 0x0003
RES_XML_START_ELEMENT_TYPE = 0x0102
RES_XML_RESOURCE_MAP_TYPE = 0x0180
UTF8_FLAG = 1 << 8

TYPE_STRING = 0x03
TYPE_INT_DEC = 0x10
TYPE_INT_HEX = 0x11
TYPE_INT_BOOLEAN = 0x12

# android: attribute resource ids, for manifests whose attribute names were stripped
ANDROID_ATTRS = {
 0x0101020c: 'minSdkVersion',
 0x01010270: 'targetSdkVersion',
 0x0101021b: 'versionCode',
 0x0101021c: 'versionName',
}


def _strings(data, off):
 _type, header_size, _size, count, _style_count, flags, strings_start, _styles_start = struct.unpack_from('<HHIIIIII', data, off)
 offsets = struct.unpack_from('<%dI' % count, data, off + header_size)
 base = off + strings_start
 result = []
 for o in offsets:
  p = base + o
  if flags & UTF8_FLAG:
   p += 2 if data[p] & 0x80 else 1  # utf-16 length
   n = data[p]
   if n & 0x80:
    n = ((n & 0x7f) << 8) | data[p + 1]
    p += 1
   p += 1
   result.append(data[p:p + n].decode('utf-8'))
  else:
   n, = struct.unpack_from('<H', data, p)
   if n & 0x8000:
    n = ((n & 0x7fff) << 16) | struct.unpack_from('<H', data, p + 2)[0]
    p += 2
   p += 2
   result.append(data[p:p + 2 * n].decode('utf-16le'))
 return result


def parse(data):
 """Returns [(element name, {attribute name: value})] for each start element."""
 type, header_size, size = struct.unpack_from('<HHI', data, 0)
 if type != RES_XML_TYPE:
  raise ValueError('Not a binary XML file')
 strings = []
 resource_ids = []
 elements = []
 off = header_size
 while off < size:
  type, header_size, chunk_size = struct.unpack_from('<HHI', data, off)
  if type == RES_STRING_POOL_TYPE:
   strings = _strings(data, off)
  elif type == RES_XML_RESOURCE_MAP_TYPE:
   resource_ids = struct.unpack_from('<%dI' % ((chunk_size - header_size) // 4), data, off + header_size)
  elif type == RES_XML_START_ELEMENT_TYPE:
   p = off + header_size
   _ns, name, attr_start, attr_size, attr_count = struct.unpack_from('<iiHHH', data, p)
   attrs = {}
   for i in range(attr_count):
    a = p + attr_start + i * attr_size
    _ans, aname, raw, _vsize, _res0, vtype, vdata = struct.unpack_from('<iiiHBBI', data, a)
    key = ANDROID_ATTRS.get(resource_ids[aname]) if aname < len(resource_ids) else None
    key = key or strings[aname]
    if vtype == TYPE_STRING or raw >= 0:
     value = strings[raw if raw >= 0 else vdata]
    elif vtype in (TYPE_INT_DEC, TYPE_INT_HEX):
     value = vdata
    elif vtype == TYPE_INT_BOOLEAN:
     value = vdata != 0
    else:
     value = vdata
    attrs[key] = value
   elements.append((strings[name], attrs))
  off += chunk_size
 return elements
