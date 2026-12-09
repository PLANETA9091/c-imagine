"""Exercise the fluid-sample archive fetch against a loopback HTTP fixture."""
import os
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
import subprocess
import tempfile
from threading import Thread
import unittest


class FetchTest(unittest.TestCase):
    def fetch(self, statuses):
        attempts = []

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                attempts.append(self.path)
                status = statuses[min(len(attempts), len(statuses)) - 1]
                self.send_response(status)
                self.end_headers()
                self.wfile.write(b'archive' if status == 200 else b'error')

            def log_message(self, *args):
                pass

        with HTTPServer(('127.0.0.1', 0), Handler) as server, tempfile.TemporaryDirectory() as tmp:
            thread = Thread(target=server.serve_forever)
            thread.start()
            try:
                target = Path(tmp) / 'faces.zip'
                result = subprocess.run(['bash', Path(__file__).with_name('gallery-artifact-fetch.sh'),
                                         '123', target], capture_output=True, timeout=30,
                                        env={**os.environ, 'GH_TOKEN': 'fixture', 'NO_PROXY': '*',
                                             'GITHUB_REPOSITORY': 'local/gallery',
                                             'GITHUB_API_URL': f'http://127.0.0.1:{server.server_port}'})
                return result, attempts, target.read_bytes() if target.exists() else None
            finally:
                server.shutdown()
                thread.join()

    def test_transient_error_recovers(self):
        result, attempts, data = self.fetch([503, 200])
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(attempts, ['/repos/local/gallery/actions/artifacts/123/zip'] * 2)
        self.assertEqual(data, b'archive')

    def test_missing_archive_stays_a_failure(self):
        result, attempts, data = self.fetch([404])
        self.assertEqual(result.returncode, 22, result.stderr)
        self.assertEqual(len(attempts), 1)
        self.assertFalse(data)


if __name__ == '__main__':
    unittest.main()
