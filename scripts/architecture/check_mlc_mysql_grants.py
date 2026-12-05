#!/usr/bin/env python3
"""Offline, fail-closed check of the direct grants of a dedicated MLC runtime account."""
import argparse
import re
import sys

DML = frozenset({'SELECT', 'INSERT', 'UPDATE', 'DELETE'})
NAME = re.compile(r'[a-z][a-z0-9_]{0,63}', re.ASCII)
HOST = re.compile(r'[a-zA-Z0-9][a-zA-Z0-9.:-]{0,252}', re.ASCII)
GRANT = re.compile(r'GRANT ([A-Z, ]+) ON (\*\.\*|`[^`]+`\.\*) TO (`[^`]+`@`[^`]+`)', re.ASCII)


def check_grants(lines, *, schema, user, host, partial_revokes, mandatory_roles):
    """Return generic error codes only; never echo raw grants or account details.

    Intentional restricted policy: no roles, global rights, grant option, or DDL.
    This checks a supplied transcript, not the provenance or live server state.
    """
    if not NAME.fullmatch(schema) or not NAME.fullmatch(user) or not HOST.fullmatch(host):
        return ['INVALID_EXPECTED_IDENTITY']
    if partial_revokes not in ('ON', 'OFF') or mandatory_roles != '':
        return ['UNSUPPORTED_SERVER_POLICY']
    # MySQL schema-level GRANT names have wildcard semantics when OFF.
    literal = schema.replace('_', r'\_') if partial_revokes == 'OFF' else schema
    expected_scope = f'`{literal}`.*'
    expected_account = f'`{user}`@`{host}`'
    errors = []
    observed = set()
    usage = False
    for raw in lines:
        line = raw.rstrip('\r\n')
        if not line:
            continue
        match = GRANT.fullmatch(line)
        if not match:
            errors.append('UNRECOGNIZED_OR_DELEGATED_GRANT')
            continue
        rights, scope, account = match.groups()
        if account != expected_account:
            errors.append('ACCOUNT_MISMATCH')
            continue
        if scope == '*.*' and rights == 'USAGE':
            usage = True
            continue
        if scope != expected_scope:
            errors.append('NON_EXACT_SCHEMA_SCOPE')
            continue
        parts = rights.split(', ')
        if not set(parts) <= DML:
            errors.append('NON_RUNTIME_PRIVILEGE')
            continue
        observed.update(parts)
    if not usage:
        errors.append('MISSING_USAGE_BASELINE')
    if observed != DML:
        errors.append('MISSING_RUNTIME_PRIVILEGES')
    return sorted(set(errors))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--schema', required=True)
    parser.add_argument('--user', required=True)
    parser.add_argument('--host', required=True)
    parser.add_argument('--partial-revokes', required=True, choices=['ON', 'OFF'])
    parser.add_argument('--mandatory-roles', required=True,
                        help='Value of @@GLOBAL.mandatory_roles; only empty is accepted')
    args = parser.parse_args()
    errors = check_grants(sys.stdin, schema=args.schema, user=args.user,
                          host=args.host, partial_revokes=args.partial_revokes,
                          mandatory_roles=args.mandatory_roles)
    if errors:
        print('REFUS: ' + ', '.join(errors))
        return 1
    print('OK: transcript compatible with restricted MLC runtime grant policy')
    return 0


if __name__ == '__main__':
    sys.exit(main())
