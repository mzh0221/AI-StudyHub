import sys
import unittest
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import verify

class VerifyTests(unittest.TestCase):
    def test_verification_environment_preserves_local_settings_without_mutation(self):
        local={'POSTGRES_PASSWORD':'db-test-only','CUSTOM_SETTING':'configured'}
        with patch.object(verify,'environment',return_value=local):
            env=verify.verification_environment()
        self.assertEqual('db-test-only',env['POSTGRES_PASSWORD'])
        self.assertEqual('configured',env['CUSTOM_SETTING'])
        self.assertIn('DEEPSEEK_API_KEY',env)
        self.assertNotIn('DEEPSEEK_API_KEY',local)

    def test_maven_gets_database_environment_and_integration_flag(self):
        with patch.object(verify,'environment',return_value={'POSTGRES_PASSWORD':'db-test-only'}), \
             patch.object(verify.shutil,'which',return_value='/test/mvn'), \
             patch.object(verify.subprocess,'run') as run, \
             patch.object(sys,'argv',['verify.py','--integration']):
            verify.main()
        maven=next(call for call in run.call_args_list if call.args[0][0]=='/test/mvn')
        self.assertEqual('db-test-only',maven.kwargs['env']['POSTGRES_PASSWORD'])
        self.assertIn('-Dstudyhub.integration=true',maven.args[0])
        self.assertEqual(4,run.call_count)

if __name__=='__main__':unittest.main()
