#!/usr/bin/env node
/**
 * Thin Komodo Procedure entrypoint. Komodo supplies non-secret paths and
 * immutable image/provenance values as environment variables; the harness
 * remains the policy owner and never receives credentials on its command line.
 */
import { main } from './dev-harness.mjs';

const value = (name) => process.env[name]?.trim();
const args = [];
const packagePath = value('ODOMETRIX_HARNESS_PACKAGE');
if (packagePath) args.push('--package', packagePath);
else {
  const packageDir = value('ODOMETRIX_HARNESS_PACKAGE_DIR');
  if (!packageDir) {
    console.error('dev-harness-procedure: ODOMETRIX_HARNESS_PACKAGE or ODOMETRIX_HARNESS_PACKAGE_DIR is required.');
    process.exitCode = 1;
    process.exit();
  }
  args.push('--latest-package-dir', packageDir);
}

const required = {
  ODOMETRIX_HARNESS_BASELINE_IMAGE: '--baseline-image',
  ODOMETRIX_HARNESS_DEV_IMAGE: '--dev-image',
  ODOMETRIX_HARNESS_PRODUCTION_ROOT: '--production-root',
  ODOMETRIX_HARNESS_PRODUCTION_PORT: '--production-port',
  ODOMETRIX_HARNESS_TEST_ROOT: '--test-root',
  ODOMETRIX_HARNESS_ENV_FILE: '--env-file',
  ODOMETRIX_HARNESS_COMPOSE_FILE: '--compose-file',
  ODOMETRIX_HARNESS_PROJECT: '--project',
};
for (const [name, flag] of Object.entries(required)) {
  const current = value(name);
  if (!current) {
    console.error(`dev-harness-procedure: ${name} is required.`);
    process.exitCode = 1;
    process.exit();
  }
  args.push(flag, current);
}

const optional = {
  ODOMETRIX_HARNESS_SHA256: '--sha256',
  ODOMETRIX_HARNESS_SOURCE_SHA: '--source-sha',
  ODOMETRIX_HARNESS_PRERELEASE_TAG: '--prerelease-tag',
  ODOMETRIX_HARNESS_COMPOSE_SOURCE_SHA: '--compose-source-sha',
  ODOMETRIX_HARNESS_KOMODO_REVISION: '--komodo-revision',
  ODOMETRIX_HARNESS_HEALTH_HOST: '--health-host',
  ODOMETRIX_HARNESS_PORT: '--port',
};
for (const [name, flag] of Object.entries(optional)) {
  const current = value(name);
  if (current) args.push(flag, current);
}

if (value('ODOMETRIX_HARNESS_RESET_TEST_STORAGE')?.toLowerCase() === 'true') args.push('--reset-test-storage');
if (value('ODOMETRIX_HARNESS_PLAN_ONLY')?.toLowerCase() === 'true') args.push('--plan');
else args.push('--execute');

await main(args);
