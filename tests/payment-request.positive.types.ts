import type { PaymentRequest } from '@sadbytes/react-native-razorpay-customui';

export const validPaymentRequests = [
  {
    amount: 12500,
    currency: 'INR',
    nativeOptions: { experimental_option: true },
    orderId: 'order_without_instrument',
  },
  {
    amount: 12500,
    card: {
      cvv: '123',
      expiryMonth: '12',
      expiryYear: '30',
      number: '4111111111111111',
    },
    currency: 'INR',
    method: 'card',
    orderId: 'order_card',
  },
  {
    amount: 12500,
    bank: 'HDFC',
    currency: 'INR',
    method: 'netbanking',
    orderId: 'order_netbanking',
  },
  {
    amount: 12500,
    currency: 'INR',
    method: 'wallet',
    orderId: 'order_wallet',
    wallet: 'payzapp',
  },
  {
    amount: 12500,
    currency: 'INR',
    flow: 'collect',
    method: 'upi',
    orderId: 'order_upi_collect',
    vpa: 'test@upi',
  },
  {
    amount: 12500,
    currency: 'INR',
    flow: 'intent',
    method: 'upi',
    orderId: 'order_upi_intent',
    upiAppPackageName: 'com.phonepe.app',
  },
  {
    amount: 12500,
    card: {
      cvv: '123',
      expiryMonth: '12',
      expiryYear: '30',
      number: '4111111111111111',
    },
    currency: 'INR',
    emiDuration: 6,
    method: 'emi',
    orderId: 'order_emi',
  },
] as const satisfies readonly PaymentRequest[];
