import tempfile
import unittest
import uuid
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'server'))
from server import Database


class SyncTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.db = Database(Path(self.tmp.name) / 'data.db')
        self.task_id = str(uuid.uuid4())

    def tearDown(self):
        self.tmp.cleanup()

    def send(self, fields, opid=None):
        return self.db.apply([{
            'op_id': opid or str(uuid.uuid4()), 'id': self.task_id,
            'kind': 'task', 'fields': fields,
        }])

    def test_two_devices_update_different_fields(self):
        self.send({'title': 'Call client', 'whenBucket': 'inbox', 'completed': False})
        self.send({'completed': True})
        self.send({'notes': 'Moved to Thursday'})
        task = self.db.state()['items'][0]
        self.assertTrue(task['completed'])
        self.assertEqual(task['notes'], 'Moved to Thursday')
        self.assertEqual(task['title'], 'Call client')
        self.assertEqual(self.db.state()['revision'], 3)

    def test_retry_is_idempotent(self):
        opid = str(uuid.uuid4())
        self.send({'title': 'Item'}, opid)
        self.assertEqual(self.send({'title': 'Overwritten'}, opid)['applied'], 0)
        self.assertEqual(self.db.state()['items'][0]['title'], 'Item')

    def test_delete_tombstone(self):
        self.send({'title': 'Item'})
        self.send({'deleted': True})
        self.assertTrue(self.db.state()['items'][0]['deleted'])

    def test_invalid_fields_rejected(self):
        with self.assertRaises(ValueError):
            self.send({'unknown': 1})


if __name__ == '__main__':
    unittest.main()
