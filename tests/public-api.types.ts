import {
  createRazorpayCustomUI,
  type RazorpayCustomUIClient,
} from '@sadbytes/react-native-razorpay-customui';

const cardPayment = {
  amount: 12500,
  card: {
    cvv: '123',
    expiryMonth: '12',
    expiryYear: '30',
    number: '4111111111111111',
  },
  currency: 'INR',
  method: 'card',
  orderId: 'order_test_fixture',
} as const;

/**
 * Compile-only consumer fixture. A removed namespace, renamed method, or
 * incompatible request/result type fails `bun run typecheck`.
 */
export function assertPublicApi(client: RazorpayCustomUIClient) {
  return {
    sdkVersions: client.sdk.getVersions(),
    paymentMethods: client.paymentMethods.get({ currency: 'INR' }),
    upiApps: client.upi.getApps({ recurring: true }),
    vpa: client.upi.validateVpa('test@upi'),
    gpay: client.upi.isUserRegisteredOnGPay('9000000000'),
    recommendations: client.recommendations.get({ amount: '12500' }),
    subscription: client.subscriptions.getAmount({
      subscriptionId: 'sub_test_fixture',
    }),
    bankLogo: client.assets.getBankLogo('HDFC'),
    walletLogo: client.assets.getWalletLogo('payzapp'),
    walletSquareLogo: client.assets.getWalletSquareLogo('payzapp'),
    credInstalled: client.wallets.isCredInstalled(),
    credPayment: client.wallets.payWithCred({ order_id: 'order_test_fixture' }),
    amazonPay: client.wallets.payWithAmazonPay({
      order_id: 'order_test_fixture',
    }),
    externalPayment: client.externalPayments.submit({
      entityIds: ['entity_test_fixture'],
      options: { order_id: 'order_test_fixture' },
    }),
    turboInitialize: client.upiTurbo.initialize({
      sessionToken: 'session_test_fixture',
    }),
    turboUpdate: client.upiTurbo.updateSession({
      sessionToken: 'session_test_fixture_2',
    }),
    turboAccounts: client.upiTurbo.accounts.perform({ action: 'getLinked' }),
    turboBalance: client.upiTurbo.balance.get({ account: { id: 'account_1' } }),
    turboPin: client.upiTurbo.pin.perform({
      account: { id: 'account_1' },
      action: 'setWithUi',
    }),
    turboTpv: client.upiTurbo.tpv.perform({
      action: 'configure',
      bankAccount: { id: 'bank_account_1' },
    }),
    turboMandates: client.upiTurbo.mandates.perform({ action: 'list' }),
    turboPayment: client.upiTurbo.payments.submit({
      order_id: 'order_test_fixture',
    }),
    turboClear: client.upiTurbo.clear(),
    turboDestroy: client.upiTurbo.destroy(),
    cardValidation: client.cards.validate('4111111111111111'),
    otpEligibility: client.cards.otp.getEligibility(cardPayment),
    otpData: client.cards.otp.getData(),
    otpSubmit: client.cards.otp.submit({ otp: '123456' }),
    otpResend: client.cards.otp.resend(),
    otpRedirect: client.cards.otp.redirect(),
    otpCancel: client.cards.otp.cancel(),
    payment: client.payments.submit(cardPayment),
  };
}

export const publicFactoryFixture = (): RazorpayCustomUIClient =>
  createRazorpayCustomUI({ keyId: 'rzp_test_fixture' });
