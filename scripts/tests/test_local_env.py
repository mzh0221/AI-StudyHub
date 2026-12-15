import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import local_env

class LocalEnvironmentTests(unittest.TestCase):
    def test_original_and_renamed_idea_config_are_supported(self):
        for filename in ('BackendApplication.local.run.xml','BackendApplication-local.run.xml'):
            with self.subTest(filename=filename),tempfile.TemporaryDirectory() as directory:
                root=Path(directory);(root/'.run').mkdir()
                (root/'.env').write_text('DEEPSEEK_API_KEY=\nPOSTGRES_PASSWORD=db-fixture\n')
                (root/'.run'/filename).write_text('<component><configuration><envs><env name="DEEPSEEK_API_KEY" value="test-placeholder"/><env name=" SERVER_PORT" value="8080"/></envs></configuration></component>')
                with patch.object(local_env,'ROOT',root),patch.dict(os.environ,{},clear=True):
                    env=local_env.environment()
                self.assertEqual('test-placeholder',env['DEEPSEEK_API_KEY'])
                self.assertEqual('db-fixture',env['POSTGRES_PASSWORD'])
                self.assertEqual('8080',env['SERVER_PORT'])
                self.assertNotIn(' SERVER_PORT',env)
    def test_existing_environment_has_priority_over_local_files(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory);(root/'.run').mkdir()
            (root/'.env').write_text('DEEPSEEK_API_KEY=env-file-placeholder\n')
            (root/'.run/BackendApplication-local.run.xml').write_text('<component><env name="DEEPSEEK_API_KEY" value="idea-placeholder"/></component>')
            with patch.object(local_env,'ROOT',root),patch.dict(os.environ,{'DEEPSEEK_API_KEY':'process-placeholder'},clear=True):
                self.assertEqual('process-placeholder',local_env.environment()['DEEPSEEK_API_KEY'])

if __name__=='__main__':unittest.main()
