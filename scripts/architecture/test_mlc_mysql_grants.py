import subprocess
import sys
import unittest
from pathlib import Path
from check_mlc_mysql_grants import check_grants


ACCOUNT = '`mlcapp`@`localhost`'
USAGE = f'GRANT USAGE ON *.* TO {ACCOUNT}'
RIGHTS = 'SELECT, INSERT, UPDATE, DELETE'


def grant(scope=r'`mlc\_rh`.*', rights=RIGHTS, account=ACCOUNT):
    return f'GRANT {rights} ON {scope} TO {account}'


def check(lines, **kwargs):
    options = dict(schema='mlc_rh', user='mlcapp', host='localhost',
                   partial_revokes='OFF', mandatory_roles='')
    options.update(kwargs)
    return check_grants(lines, **options)


class RuntimeGrantPolicyTest(unittest.TestCase):
    def test_escaped_schema_off(self):
        self.assertEqual(check([USAGE, grant()]), [])

    def test_literal_schema_on(self):
        self.assertEqual(check([USAGE, grant('`mlc_rh`.*')], partial_revokes='ON'), [])

    def test_new_schema_without_wildcards(self):
        self.assertEqual(check([USAGE, grant('`mlcrh`.*')], schema='mlcrh'), [])

    def test_split_privileges(self):
        self.assertEqual(check([USAGE, grant(rights='SELECT, INSERT'),
                                grant(rights='UPDATE, DELETE')]), [])

    def test_unescaped_underscore_off(self):
        self.assertIn('NON_EXACT_SCHEMA_SCOPE', check([USAGE, grant('`mlc_rh`.*')]))

    def test_percent_scope(self):
        self.assertIn('NON_EXACT_SCHEMA_SCOPE', check([USAGE, grant('`mlc%`.*')]))

    def test_other_schema_even_with_valid_grant(self):
        self.assertIn('NON_EXACT_SCHEMA_SCOPE', check([USAGE, grant(), grant('`other`.*')]))

    def test_global_privilege(self):
        self.assertIn('NON_EXACT_SCHEMA_SCOPE', check([USAGE, grant(), grant('*.*', 'FILE')]))

    def test_all_privileges(self):
        self.assertIn('NON_RUNTIME_PRIVILEGE', check([USAGE, grant(rights='ALL PRIVILEGES')]))

    def test_ddl(self):
        self.assertIn('NON_RUNTIME_PRIVILEGE', check([USAGE, grant(), grant(rights='CREATE')]))

    def test_grant_option(self):
        self.assertIn('UNRECOGNIZED_OR_DELEGATED_GRANT',
                      check([USAGE, grant() + ' WITH GRANT OPTION']))

    def test_role(self):
        self.assertIn('UNRECOGNIZED_OR_DELEGATED_GRANT',
                      check([USAGE, grant(), f'GRANT `role`@`%` TO {ACCOUNT}']))

    def test_mandatory_role(self):
        self.assertIn('UNSUPPORTED_SERVER_POLICY', check([USAGE, grant()], mandatory_roles='role'))

    def test_different_account(self):
        self.assertIn('ACCOUNT_MISMATCH', check([USAGE, grant(account='`other`@`localhost`')]))

    def test_wildcard_host(self):
        self.assertIn('INVALID_EXPECTED_IDENTITY', check([USAGE, grant()], host='%'))

    def test_missing_right(self):
        self.assertIn('MISSING_RUNTIME_PRIVILEGES', check([USAGE, grant(rights='SELECT')]))

    def test_empty_transcript(self):
        self.assertEqual(check([]), ['MISSING_RUNTIME_PRIVILEGES', 'MISSING_USAGE_BASELINE'])

    def test_cli_refusal_redacts_input(self):
        script = Path(__file__).with_name('check_mlc_mysql_grants.py')
        marker = 'FICTIONAL_UNRECOGNIZED_PAYLOAD'
        args = [sys.executable, str(script), '--schema', 'mlc_rh', '--user', 'mlcapp',
                '--host', 'localhost', '--partial-revokes', 'OFF', '--mandatory-roles', '']
        result = subprocess.run(args, input='\n'.join([USAGE, grant(), marker]),
                                text=True, capture_output=True, check=False)
        self.assertEqual(result.returncode, 1)
        self.assertNotIn(marker, result.stdout + result.stderr)


if __name__ == '__main__':
    unittest.main()
