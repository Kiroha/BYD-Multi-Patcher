import hashlib
from pathlib import Path
import unittest
import zipfile
import manifest


class DiagnosticManifestTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        source = Path(__file__).resolve().parents[2] / 'Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complet.apk'
        with zipfile.ZipFile(source) as apk: cls.original = apk.read('AndroidManifest.xml')
        cls.patched = manifest.patch(cls.original)

    def test_original_nodes_preserved_except_factory(self):
        before, after = manifest.elements(self.original), manifest.elements(self.patched)
        original_activity_count = sum(tag == 'activity' for _, tag, _ in before)
        self.assertEqual(sum(tag == 'activity' for _, tag, _ in after), original_activity_count + 1)
        def normalized(nodes):
            result = []
            for path, tag, attrs in nodes:
                if tag == 'activity' and any(a['value'] == manifest.ACTIVITY for a in attrs): break
                data = [(a['namespace'], a['name'], a['resource'] or 0, a['type'],
                         'FACTORY' if a['name'] == 'appComponentFactory' else a['value']) for a in attrs]
                result.append((path, tag, data))
            return result
        # The added Activity is appended at application end; all original elements precede it.
        self.assertEqual(normalized(before), normalized(after))

    def test_diagnostic_process_and_launcher(self):
        nodes = manifest.elements(self.patched)
        activity = next(attrs for _, tag, attrs in nodes if tag == 'activity' and any(a['value'] == manifest.ACTIVITY for a in attrs))
        values = {a['name']: a['value'] for a in activity}
        self.assertEqual(values['process'], ':byd_diagnostic')
        self.assertEqual(values['taskAffinity'], 'com.waze.byd_diagnostic')
        self.assertEqual(values['label'], 'Diagnostic Waze')
        self.assertEqual(values['exported'], 0xffffffff)
        self.assertEqual([a['resource'] for a in activity], sorted(a['resource'] for a in activity))
        app = next(attrs for _, tag, attrs in nodes if tag == 'application')
        self.assertEqual(next(a['value'] for a in app if a['name'] == 'name'), 'com.waze.mobile.WazeMobileApplication')
        self.assertEqual(next(a['value'] for a in app if a['name'] == 'appComponentFactory'), manifest.FACTORY)

    def test_reject_wrong_or_repeated_input(self):
        with self.assertRaises(ValueError): manifest.patch(self.original + b'x')
        with self.assertRaises(ValueError): manifest.patch(self.patched)

    def test_old_resource_map_is_byte_preserved(self):
        original = next(c for k, _, c in manifest.chunks(self.original) if k == 0x180)
        patched = next(c for k, _, c in manifest.chunks(self.patched) if k == 0x180)
        self.assertEqual(original[8:], patched[8:len(original)])
        before = manifest.elements(self.original)[0]
        after = manifest.elements(self.patched)[0]
        self.assertEqual([(a['name'], a['resource'] or 0, a['value']) for a in before[2]],
                         [(a['name'], a['resource'] or 0, a['value']) for a in after[2]])


if __name__ == '__main__': unittest.main()
