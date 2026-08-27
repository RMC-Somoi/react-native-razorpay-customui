import type { PaymentRequest } from '@sadbytes/react-native-razorpay-customui';

function acceptPaymentRequest(_request: PaymentRequest): void {}

acceptPaymentRequest({
  amount: 12500,
  // @ts-expect-error Card payments require CVV.
  card: {
    expiryMonth: '12',
    expiryYear: '30',
    number: '4111111111111111',
  },
  currency: 'INR',
  method: 'card',
  orderId: 'order_card',
});

// @ts-expect-error Card payments require card details.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  method: 'card',
  orderId: 'order_card',
});

// @ts-expect-error EMI payments require a duration.
acceptPaymentRequest({
  amount: 12500,
  card: {
    cvv: '123',
    expiryMonth: '12',
    expiryYear: '30',
    number: '4111111111111111',
  },
  currency: 'INR',
  method: 'emi',
  orderId: 'order_emi',
});

// @ts-expect-error Netbanking payments require a bank.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  method: 'netbanking',
  orderId: 'order_netbanking',
});

// @ts-expect-error Wallet payments require a wallet name.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  method: 'wallet',
  orderId: 'order_wallet',
});

// @ts-expect-error UPI payments require a flow.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  method: 'upi',
  orderId: 'order_upi',
});

// @ts-expect-error UPI collect payments require a VPA.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  flow: 'collect',
  method: 'upi',
  orderId: 'order_upi_collect',
});

// @ts-expect-error UPI intent payments require an app package name.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  flow: 'intent',
  method: 'upi',
  orderId: 'order_upi_intent',
});

// @ts-expect-error Instrument fields require a payment method.
acceptPaymentRequest({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_without_method',
  wallet: 'payzapp',
});

// @ts-expect-error Card payments cannot include netbanking fields.
acceptPaymentRequest({
  amount: 12500,
  bank: 'HDFC',
  card: {
    cvv: '123',
    expiryMonth: '12',
    expiryYear: '30',
    number: '4111111111111111',
  },
  currency: 'INR',
  method: 'card',
  orderId: 'order_card',
});
