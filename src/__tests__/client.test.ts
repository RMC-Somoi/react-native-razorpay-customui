import { describe, expect, test } from 'vitest';

import { createRazorpayCustomUI } from '../client/unsupported';

describe('unsupported-platform client', () => {
  test('validates configuration consistently', () => {
    expect(() => createRazorpayCustomUI({ keyId: '  ' })).toThrow(
      'keyId must not be empty.'
    );
  });

  test('rejects operations with a stable unavailable error', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(client.sdk.getVersions()).rejects.toMatchObject({
      code: 'E_UNAVAILABLE',
    });
  });
});
