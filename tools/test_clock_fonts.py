"""In-memory checks for the product clock face registration."""
import unittest
from xml.etree import ElementTree as ET
from xml.parsers.expat import ExpatError

if __package__:
    from .image import clock_fonts_xml, Ext4
else:
    from image import clock_fonts_xml, Ext4

HEAD=b'''<?xml version="1.0" encoding="utf-8"?>
<!-- SPDX-License-Identifier: Apache-2.0 -->
<fonts-modification version="1">
    <!-- google-sans-flex-clock -->
    <family customizationType="new-named-family" name="google-sans-clock">
        <font>Old.ttf<axis tag="ROND" stylevalue="100"/></font>
    </family>
    <family customizationType="new-named-family" name="other">
        <font>Old.ttf</font>
    </family>
'''
FAMILY=b'''    <family name="google-sans-flex-clock" customizationType="new-named-family">
        <!-- Keep the following axis -->
        <font>Old.ttf
            <axis tag="ROND" stylevalue="100"/>
        </font>
    </family>
'''
TAIL=b'''    <alias name="other-bold" to="other" weight="700"/>
</fonts-modification>
<!-- End -->
'''


class ClockFontsTest(unittest.TestCase):
    def check_registration(self, data):
        root=ET.fromstring(data)
        self.assertEqual(root.tag,'fonts-modification')
        self.assertEqual(root.get('version'),'1')
        families=root.findall("./family[@name='google-sans-flex-clock']")
        self.assertEqual(len(families),1)
        family=families[0]
        self.assertEqual(family.get('customizationType'),'new-named-family')
        self.assertEqual(family.findtext('font').strip(),'VosClock.ttf')
        self.assertEqual(family.find("font/axis[@tag='ROND']").get('stylevalue'),'100')
        self.assertEqual(clock_fonts_xml(data),data)

    def test_only_one_filename_changes(self):
        for newline in (b'\n',b'\r\n'):
            result=clock_fonts_xml((HEAD+FAMILY+TAIL).replace(b'\n',newline))
            expected=HEAD+FAMILY.replace(b'Old.ttf',b'VosClock.ttf')+TAIL
            self.assertEqual(result,expected.replace(b'\n',newline))
            self.check_registration(result)

    def test_add_when_absent(self):
        added=clock_fonts_xml(HEAD+TAIL)
        self.check_registration(added)
        self.assertTrue(added.startswith(HEAD+TAIL.split(b'</fonts-modification>')[0]))
        self.assertTrue(added.endswith(b'</fonts-modification>\n<!-- End -->\n'))
        for source in (None,b'<fonts-modification version="1"/>'):
            result=clock_fonts_xml(source)
            self.check_registration(result)
            self.assertEqual(len(ET.fromstring(result)),1)

    def test_reject_ambiguous_malformed_or_wrong_axis(self):
        for xml in (b'bad',b'<wrong/>',HEAD+FAMILY+FAMILY+TAIL,
                    HEAD+FAMILY.replace(b'100',b'0')+TAIL,
                    HEAD+FAMILY.replace(b'new-named-family',b'unsupported')+TAIL):
            with self.assertRaises((ExpatError,ValueError,ET.ParseError)):
                clock_fonts_xml(xml)

    def test_product_and_system_as_root_paths(self):
        class Memory:
            def __init__(self):self.files={}
            def exists(self,path):return path in self.files
            def info(self,path):return ''
            def read(self,path):return self.files[path]
            def write(self,path,data):self.files[path]=data
        for product in ('','/system/product'):
            fs=Memory()
            location=product+'/etc/fonts_customization.xml'
            if product:fs.files[location]=HEAD+FAMILY+TAIL
            Ext4.install(fs,product)
            self.assertEqual(fs.files[product+'/fonts/VosClock.ttf'].name,'VosSystemClock.ttf')
            self.check_registration(fs.files[location])


if __name__=='__main__':
    unittest.main()
