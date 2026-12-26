"""Dùng trong nang-cap.sh. chen.py TỆP khóa=giá_trị…: thêm mục vào tệp cài đặt (giá trị trống = xóa mục). chen.py --so TRƯỚC SAU: mục nào mất."""
import sys
import xml.etree.ElementTree as E

if sys.argv[1] == '--so':
    a, b = ({x.get('name'): (x.text, x.get('value')) for x in E.parse(f).getroot()} for f in sys.argv[2:4])
    print('  mục cũ:', sorted(a))
    print('  mục mất sau khi nâng cấp:', sorted(set(a) - set(b)))
else:
    t = E.parse(sys.argv[1]); r = t.getroot()
    for kv in sys.argv[2:]:
        k, v = kv.split('=', 1)
        for x in [x for x in r if x.get('name') == k]:
            r.remove(x)
        if v in ('true', 'false'):
            E.SubElement(r, 'boolean', name=k, value=v)
        elif v.isdigit():
            E.SubElement(r, 'int', name=k, value=v)
        elif v:
            E.SubElement(r, 'string', name=k).text = v
    t.write(sys.argv[1], encoding='utf-8', xml_declaration=True)
