import NativeRazorpayCustomUI from '../NativeRazorpayCustomUI';
import {
  assertNonEmpty,
  operations,
  parseJson,
  serializePaymentRequest,
  toRazorpayCustomUIError,
} from '../contract';
import type {
  CardValidation,
  JsonObject,
  NativeSdkVersions,
  PaymentMethods,
  PaymentSuccess,
  RazorpayCustomUIClient,
  RazorpayCustomUIConfig,
  UpiApp,
} from '../types';

type PlatformContract = {
  decodePaymentSuccess(json: string): PaymentSuccess;
};

async function invoke(operation: string, payload: JsonObject): Promise<string> {
  try {
    return await NativeRazorpayCustomUI.invoke(
      operation,
      JSON.stringify(payload)
    );
  } catch (error) {
    throw toRazorpayCustomUIError(error);
  }
}

export function createNativeClient(
  config: RazorpayCustomUIConfig,
  platform: PlatformContract
): RazorpayCustomUIClient {
  assertNonEmpty(config.keyId, 'keyId');
  const withKey = (payload: JsonObject = {}): JsonObject => ({
    ...payload,
    keyId: config.keyId,
  });

  return {
    sdk: {
      async getVersions() {
        const json = await invoke(operations.sdkVersions, {});
        return parseJson<NativeSdkVersions>(json, operations.sdkVersions);
      },
    },
    paymentMethods: {
      async get(options = {}) {
        const { nativeOptions, ...typedOptions } = options;
        const json = await invoke(
          operations.paymentMethodsGet,
          withKey({ ...nativeOptions, ...typedOptions })
        );
        const raw = parseJson<JsonObject>(json, operations.paymentMethodsGet);
        return { ...raw, raw } as PaymentMethods;
      },
    },
    upi: {
      async getApps(options = {}) {
        const payload: JsonObject = {};
        if (options.recurring !== undefined) {
          payload.recurring = options.recurring;
        }
        const json = await invoke(operations.upiAppsGet, withKey(payload));
        return parseJson<UpiApp[]>(json, operations.upiAppsGet);
      },
    },
    cards: {
      async validate(cardNumber) {
        assertNonEmpty(cardNumber, 'cardNumber');
        const json = await invoke(
          operations.cardsValidate,
          withKey({ cardNumber })
        );
        return parseJson<CardValidation>(json, operations.cardsValidate);
      },
    },
    payments: {
      async submit(request) {
        const json = await invoke(
          operations.paymentsSubmit,
          withKey({ options: serializePaymentRequest(request) })
        );
        return platform.decodePaymentSuccess(json);
      },
    },
  };
}
