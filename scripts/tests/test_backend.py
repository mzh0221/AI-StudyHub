import socket
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import backend

class BackendStartupTests(unittest.TestCase):
    def test_occupied_port_reports_how_to_stop_the_backend(self):
        with socket.socket() as listener:
            listener.bind(('127.0.0.1',0));listener.listen()
            with self.assertRaisesRegex(SystemExit,'已被占用'):
                backend.ensure_port_available(listener.getsockname()[1])

    def test_default_start_uses_8080_and_canonical_upload_directory(self):
        with tempfile.TemporaryDirectory() as folder:
            root=Path(folder);target=root/'backend/target';target.mkdir(parents=True)
            jar=target/'backend-test.jar';jar.write_bytes(b'test')
            env={'DEEPSEEK_API_KEY':'test-placeholder','POSTGRES_PASSWORD':'db-test-placeholder','SERVER_PORT':'old-value'}
            with patch.object(backend,'ROOT',root),patch.object(backend,'environment',return_value=env), \
                 patch.object(backend,'ensure_port_available') as available,patch.object(backend.os,'chdir') as chdir, \
                 patch.object(backend.os,'execvpe') as execute,patch.object(sys,'argv',['backend.py']):
                backend.main()
            available.assert_called_once_with(8080);chdir.assert_called_once_with(root/'backend')
            actual=execute.call_args.args[2]
            self.assertEqual('8080',actual['SERVER_PORT'])
            self.assertEqual(str(root/'backend/data/uploads'),actual['STUDYHUB_UPLOAD_DIRECTORY'])

if __name__=='__main__':unittest.main()
