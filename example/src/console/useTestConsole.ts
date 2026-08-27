import { useRef, useState } from 'react';
import {
  createRazorpayCustomUI,
  RazorpayCustomUIError,
} from '@sadbytes/react-native-razorpay-customui';
import type {
  PaymentMethods,
  PaymentSuccess,
  UpiApp,
} from '@sadbytes/react-native-razorpay-customui';

const TEST_CARD = {
  cvv: '123',
  expiryMonth: '12',
  expiryYear: '30',
  number: '4111111111111111',
} as const;

type ResultTone = 'idle' | 'running' | 'success' | 'warning' | 'error';
export type ConsoleResult = {
  detail: string;
  title: string;
  tone: ResultTone;
};
type ActionResult = Omit<ConsoleResult, 'tone'> & {
  tone?: Exclude<ResultTone, 'idle' | 'running'>;
};

function summarizeError(
  error: unknown,
  unavailableSubject?: string
): ActionResult {
  if (error instanceof RazorpayCustomUIError) {
    if (error.code === 'E_UNAVAILABLE') {
      return {
        detail: `${unavailableSubject ?? 'This capability'} needs platform support or a registered host adapter. No checkout fallback was opened. See example/README.md.`,
        title: 'E_UNAVAILABLE',
        tone: 'warning',
      };
    }
    if (error.code === 'E_CANCELLED') {
      return {
        detail: 'The native flow was cancelled. No payment is assumed.',
        title: 'E_CANCELLED',
        tone: 'warning',
      };
    }
    return {
      detail:
        'The operation failed. Sensitive native details are intentionally hidden here.',
      title: error.code,
      tone: 'error',
    };
  }
  return {
    detail: 'The operation failed before a safe package error was available.',
    title: 'Unexpected error',
    tone: 'error',
  };
}

function summarizeMethods(methods: PaymentMethods): string {
  const available = [
    methods.card ? 'card' : undefined,
    methods.emi ? 'EMI' : undefined,
    methods.netbanking ? 'netbanking' : undefined,
    methods.upi ? 'UPI' : undefined,
    methods.wallet ? 'wallet' : undefined,
  ].filter((method): method is string => method !== undefined);
  return available.length > 0
    ? `Available groups: ${available.join(', ')}.`
    : 'The SDK returned no enabled payment groups.';
}

function paymentSummary(payment: PaymentSuccess): ActionResult {
  return {
    detail: payment.razorpayOrderId
      ? 'A native callback was received for the server order. Verify payment state and signature on your backend before fulfillment.'
      : 'A native callback was received. Verify the server-created order on your backend before fulfillment.',
    title: 'Callback received',
  };
}

function readAmount(value: string): number {
  const amount = Number(value);
  if (!Number.isSafeInteger(amount) || amount <= 0) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      'Amount must be a positive integer.'
    );
  }
  return amount;
}

function parseBackendUrl(value: string): string {
  let url: URL;
  try {
    url = new URL(value);
  } catch {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      'Enter a valid backend URL.'
    );
  }
  const localDevelopmentHosts = new Set(['10.0.2.2', '127.0.0.1', 'localhost']);
  if (
    url.protocol !== 'https:' &&
    !(url.protocol === 'http:' && localDevelopmentHosts.has(url.hostname))
  ) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      'Use HTTPS or an allowed local development URL.'
    );
  }
  return url.toString();
}

async function withTimeout<T>(operation: Promise<T>, timeoutMillis: number) {
  let timeout: ReturnType<typeof setTimeout> | undefined;
  const expired = new Promise<never>((_, reject) => {
    timeout = setTimeout(
      () => reject(new Error('The test backend did not respond in time.')),
      timeoutMillis
    );
  });
  try {
    return await Promise.race([operation, expired]);
  } finally {
    if (timeout !== undefined) clearTimeout(timeout);
  }
}

export function useTestConsole() {
  const [keyId, setKeyId] = useState('rzp_test_');
  const [backendUrl, setBackendUrl] = useState('');
  const [orderId, setOrderId] = useState('');
  const [amount, setAmount] = useState('100');
  const [vpa, setVpa] = useState('');
  const [otp, setOtp] = useState('');
  const [subscriptionId, setSubscriptionId] = useState('');
  const [sessionToken, setSessionToken] = useState('');
  const [upiApps, setUpiApps] = useState<UpiApp[]>([]);
  const [selectedUpiApp, setSelectedUpiApp] = useState<string>();
  const [otpFlowActive, setOtpFlowActive] = useState(false);
  const [busyAction, setBusyAction] = useState<string>();
  const running = useRef(false);
  const [result, setResult] = useState<ConsoleResult>({
    detail: 'Configure test fixtures, then run one operation at a time.',
    title: 'Console ready',
    tone: 'idle',
  });

  const client = () => {
    const normalizedKeyId = keyId.trim();
    if (!/^rzp_test_[A-Za-z0-9]+$/.test(normalizedKeyId)) {
      throw new RazorpayCustomUIError(
        'E_INVALID_ARGUMENT',
        'Enter a complete Razorpay test Key ID.'
      );
    }
    return createRazorpayCustomUI({ keyId: normalizedKeyId });
  };
  const report = (outcome: ActionResult) => {
    setResult({ ...outcome, tone: outcome.tone ?? 'success' });
    setBusyAction(undefined);
    running.current = false;
  };
  const run = async (
    action: string,
    operation: () => Promise<ActionResult>,
    unavailableSubject?: string
  ) => {
    if (running.current) return;
    running.current = true;
    setBusyAction(action);
    setResult({
      detail: 'Keep this screen open until the native Promise settles.',
      title: `Running ${action}`,
      tone: 'running',
    });
    try {
      report(await operation());
    } catch (error) {
      report(summarizeError(error, unavailableSubject));
    }
  };
  const requireOrder = () => {
    if (!orderId.trim()) {
      throw new RazorpayCustomUIError(
        'E_INVALID_ARGUMENT',
        'A server order is required.'
      );
    }
    return orderId.trim();
  };
  const cardPaymentRequest = () => ({
    amount: readAmount(amount),
    card: TEST_CARD,
    currency: 'INR',
    method: 'card' as const,
    orderId: requireOrder(),
  });

  return {
    fields: {
      amount,
      backendUrl,
      keyId,
      orderId,
      otp,
      sessionToken,
      subscriptionId,
      vpa,
    },
    setFields: {
      amount: setAmount,
      backendUrl: setBackendUrl,
      keyId: setKeyId,
      orderId: setOrderId,
      otp: setOtp,
      sessionToken: setSessionToken,
      subscriptionId: setSubscriptionId,
      vpa: setVpa,
    },
    state: { busyAction, otpFlowActive, result, selectedUpiApp, upiApps },
    selectUpiApp: setSelectedUpiApp,
    actions: {
      fetchOrder: () =>
        run('test order request', async () => {
          const endpoint = parseBackendUrl(backendUrl.trim());
          const response = await withTimeout(
            fetch(endpoint, {
              body: JSON.stringify({
                amount: readAmount(amount),
                currency: 'INR',
              }),
              headers: { 'content-type': 'application/json' },
              method: 'POST',
            }),
            15_000
          );
          if (!response.ok) throw new Error('Order request failed.');
          const body: unknown = await response.json();
          if (
            typeof body !== 'object' ||
            body === null ||
            !('orderId' in body) ||
            typeof body.orderId !== 'string' ||
            !/^order_[A-Za-z0-9]+$/.test(body.orderId.trim())
          ) {
            throw new Error('Invalid order response.');
          }
          setOrderId(body.orderId.trim());
          return {
            detail:
              'A test order ID was loaded. No server response data was displayed or logged.',
            title: 'Order ready',
          };
        }),
      versions: () =>
        run('SDK versions', async () => {
          const versions = await client().sdk.getVersions();
          const installed = [
            versions.android ? `Android ${versions.android}` : undefined,
            versions.ios ? `iOS ${versions.ios}` : undefined,
          ].filter((version): version is string => version !== undefined);
          return {
            detail:
              installed.length > 0
                ? installed.join('; ')
                : 'The native module returned no platform SDK version.',
            title: 'Native SDK graph',
          };
        }),
      paymentMethods: () =>
        run('payment methods', async () => ({
          detail: summarizeMethods(
            await client().paymentMethods.get({ currency: 'INR' })
          ),
          title: 'Discovery complete',
        })),
      upiApps: () =>
        run('UPI app discovery', async () => {
          const apps = await client().upi.getApps();
          setUpiApps(apps);
          setSelectedUpiApp(apps.find((app) => app.packageName)?.packageName);
          return {
            detail:
              apps.length === 0
                ? 'No supported UPI app was discovered on this device.'
                : `${apps.length} supported UPI app${apps.length === 1 ? '' : 's'} found. Select one below.`,
            title: 'UPI discovery complete',
            tone: apps.length === 0 ? 'warning' : 'success',
          };
        }),
      validateVpa: () =>
        run('VPA validation', async () => {
          if (!vpa.trim()) {
            throw new RazorpayCustomUIError('E_INVALID_ARGUMENT', 'Enter VPA.');
          }
          const enteredVpa = vpa.trim();
          const value = await (async () => {
            try {
              return await client().upi.validateVpa(enteredVpa);
            } finally {
              setVpa('');
            }
          })();
          return {
            detail: value.isValid
              ? 'The SDK marked the supplied test VPA as valid.'
              : 'The SDK marked the supplied test VPA as invalid.',
            title: 'VPA checked',
            tone: value.isValid ? 'success' : 'warning',
          };
        }),
      validateCard: () =>
        run('card metadata', async () => {
          const value = await client().cards.validate(TEST_CARD.number);
          const metadata = [
            value.network ? `network ${value.network}` : undefined,
            value.expectedLength
              ? `expected length ${value.expectedLength}`
              : undefined,
          ].filter((item): item is string => item !== undefined);
          return {
            detail: `The masked test card is ${value.isValid ? 'valid' : 'invalid'}${metadata.length ? `; ${metadata.join(', ')}` : ''}.`,
            title: 'Card metadata checked',
            tone: value.isValid ? 'success' : 'warning',
          };
        }),
      submitUpiIntent: () =>
        run('UPI intent', async () => {
          if (!selectedUpiApp) {
            throw new RazorpayCustomUIError(
              'E_INVALID_ARGUMENT',
              'Select a discovered UPI app.'
            );
          }
          return paymentSummary(
            await client().payments.submit({
              amount: readAmount(amount),
              currency: 'INR',
              flow: 'intent',
              method: 'upi',
              orderId: requireOrder(),
              upiAppPackageName: selectedUpiApp,
            })
          );
        }),
      otpEligibility: () =>
        run('OTP eligibility', async () => {
          const value =
            await client().cards.otp.getEligibility(cardPaymentRequest());
          setOtpFlowActive(value.isEligible);
          return {
            detail: value.isEligible
              ? 'Native OTP is eligible. Request OTP data before using the remaining controls.'
              : 'Native OTP is not eligible for this test card and order.',
            title: 'OTP eligibility checked',
            tone: value.isEligible ? 'success' : 'warning',
          };
        }),
      otpData: () =>
        run('OTP data', async () => {
          const value = await client().cards.otp.getData();
          return {
            detail: value.success
              ? 'The native OTP step is ready.'
              : 'The SDK did not prepare the OTP step.',
            title: 'OTP data requested',
            tone: value.success ? 'success' : 'warning',
          };
        }),
      otpResend: () =>
        run('OTP resend', async () => {
          const value = await client().cards.otp.resend();
          return {
            detail: value.success
              ? 'The SDK accepted the resend request.'
              : 'The SDK did not accept the resend request.',
            title: 'OTP resend finished',
            tone: value.success ? 'success' : 'warning',
          };
        }),
      otpSubmit: () =>
        run('OTP submit', async () => {
          if (!otp.trim()) {
            throw new RazorpayCustomUIError('E_INVALID_ARGUMENT', 'Enter OTP.');
          }
          const value = await (async () => {
            try {
              return await client().cards.otp.submit({ otp: otp.trim() });
            } finally {
              setOtp('');
            }
          })();
          setOtpFlowActive(false);
          return value.payment
            ? paymentSummary(value.payment)
            : {
                detail:
                  'The SDK accepted OTP submission without verifiable payment metadata. Check the server-created order on your backend.',
                title: 'OTP submission accepted',
                tone: value.success ? 'success' : 'warning',
              };
        }),
      otpRedirect: () =>
        run('OTP redirect', async () => {
          const value = await client().cards.otp.redirect();
          setOtpFlowActive(false);
          return value.payment
            ? paymentSummary(value.payment)
            : {
                detail:
                  'The native redirect step finished. Verify the server order before fulfillment.',
                title: 'Redirect finished',
                tone: value.success ? 'success' : 'warning',
              };
        }),
      otpCancel: () =>
        run('OTP cancel', async () => {
          const value = await (async () => {
            try {
              return await client().cards.otp.cancel();
            } finally {
              setOtp('');
            }
          })();
          setOtpFlowActive(false);
          return {
            detail: value.success
              ? 'The OTP flow was cancelled and local OTP input was cleared.'
              : 'The SDK did not confirm cancellation.',
            title: 'OTP flow closed',
            tone: value.success ? 'success' : 'warning',
          };
        }),
      recommendations: () =>
        run('recommendations', async () => {
          await client().recommendations.get({
            amount: String(readAmount(amount)),
          });
          return {
            detail:
              'The SDK returned recommendations. Raw preference data is hidden in this console.',
            title: 'Recommendations available',
          };
        }),
      subscriptionAmount: () =>
        run('subscription amount', async () => {
          if (!subscriptionId.trim()) {
            throw new RazorpayCustomUIError(
              'E_INVALID_ARGUMENT',
              'Enter a subscription ID.'
            );
          }
          const value = await client().subscriptions.getAmount({
            subscriptionId: subscriptionId.trim(),
          });
          return {
            detail: `The SDK returned amount ${value.amount} for the subscription.`,
            title: 'Subscription checked',
          };
        }),
      credAvailability: () =>
        run(
          'CRED availability',
          async () => {
            const value = await client().wallets.isCredInstalled();
            return {
              detail: value.isInstalled
                ? 'CRED is installed on this device.'
                : 'CRED is not installed on this device.',
              title: 'CRED checked',
              tone: value.isInstalled ? 'success' : 'warning',
            };
          },
          'CRED installation lookup'
        ),
      amazonPay: () =>
        run(
          'Amazon Pay adapter',
          async () =>
            paymentSummary(
              await client().wallets.payWithAmazonPay({
                amount: String(readAmount(amount)),
                currency: 'INR',
                order_id: requireOrder(),
              })
            ),
          'Amazon Pay'
        ),
      upiTurbo: () =>
        run(
          'UPI Turbo adapter',
          async () => {
            if (!sessionToken.trim()) {
              throw new RazorpayCustomUIError(
                'E_INVALID_ARGUMENT',
                'Enter a test session token.'
              );
            }
            try {
              await client().upiTurbo.initialize({
                sessionToken: sessionToken.trim(),
              });
            } finally {
              setSessionToken('');
            }
            return {
              detail:
                'The host adapter initialized. The session token input was cleared.',
              title: 'UPI Turbo ready',
            };
          },
          'UPI Turbo'
        ),
    },
  };
}
