import { assertNonEmpty } from '../contract';
import { RazorpayCustomUIError } from '../types';
import type { RazorpayCustomUIClient, RazorpayCustomUIConfig } from '../types';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  assertNonEmpty(config.keyId, 'keyId');

  const unavailable = async (): Promise<never> => {
    throw new RazorpayCustomUIError(
      'E_UNAVAILABLE',
      'Razorpay Custom UI is only available on Android and iOS.'
    );
  };

  return {
    sdk: { getVersions: unavailable },
    paymentMethods: { get: unavailable },
    upi: { getApps: unavailable },
    cards: { validate: unavailable },
    payments: { submit: unavailable },
  };
}
