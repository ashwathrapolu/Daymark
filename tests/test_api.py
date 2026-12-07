import json
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
import uuid
from http.server import ThreadingHTTPServer
from pathlib import Path
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'server'))
from server import Database, make_handler


class APITests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.httpd = ThreadingHTTPServer(('127.0.0.1', 0), make_handler(Database(Path(cls.temp.name) / 'tasks.sqlite3'), 'test-token'))
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.httpd.shutdown()
        cls.httpd.server_close()
        cls.thread.join(timeout=5)
        cls.temp.cleanup()

    def send(self, method, path, content=None, token='test-token'):
        request = urllib.request.Request('http://127.0.0.1:%d%s' % (self.port, path),
                                         data=json.dumps(content).encode() if content is not None else None,
                                         method=method,
                                         headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
        with urllib.request.urlopen(request, timeout=5) as response:
            return json.load(response)

    def test_unauthorized_is_rejected(self):
        with self.assertRaises(urllib.error.HTTPError) as captured:
            self.send('GET', '/api/state', token='wrong')
        self.assertEqual(captured.exception.code, 401)

    def test_roundtrip(self):
        id = str(uuid.uuid4())
        self.send('POST', '/api/ops', {'ops': [
            {'op_id': str(uuid.uuid4()), 'id': id, 'kind': 'task',
             'fields': {'title': 'From Mac', 'whenBucket': 'today', 'checklist': [{'id': 'step-1', 'title': 'Read', 'done': False}]}}
        ]})
        read = self.send('GET', '/api/state')
        task = next(x for x in read['items'] if x['id'] == id)
        self.assertEqual(task['title'], 'From Mac')
        self.assertEqual(task['checklist'][0]['title'], 'Read')
        self.send('POST', '/api/ops', {'ops': [
            {'op_id': str(uuid.uuid4()), 'id': id, 'kind': 'task',
             'fields': {'completed': True, 'deadline': None}}
        ]})
        read = self.send('GET', '/api/state')
        task = next(x for x in read['items'] if x['id'] == id)
        self.assertTrue(task['completed'])
        self.assertIsNone(task['deadline'])
        self.assertEqual(task['title'], 'From Mac')


if __name__ == '__main__':
    unittest.main()
