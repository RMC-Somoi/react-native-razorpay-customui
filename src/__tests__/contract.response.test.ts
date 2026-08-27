import { describe, expect, test } from 'vitest';

import {
  decodeJson,
  readOptionalString,
  readRequiredObject,
  readRequiredString,
  requireJsonObject,
} from '../contract/response';
import { RazorpayCustomUIError } from '../types';

describe('native response readers', () => {
  test('turns parsed unknown data into trusted fields through a decoder', () => {
    expect(
      decodeJson(
        '{"id":"pay_123","data":{"status":"authorized"}}',
        'test.operation.v1',
        (value) => {
          const response = requireJsonObject(value, 'test');
          return {
            data: readRequiredObject(response, 'data', 'test'),
            id: readRequiredString(response, 'id', 'test'),
          };
        }
      )
    ).toEqual({ data: { status: 'authorized' }, id: 'pay_123' });
  });

  test('rejects malformed JSON without exposing its contents', () => {
    const secret = '4111111111111111';
    expect(() =>
      decodeJson(`{"card":"${secret}"`, 'test.operation.v1', (value) => value)
    ).toThrowError(
      expect.objectContaining({
        code: 'E_SDK',
        message: 'Razorpay returned invalid JSON for test.operation.v1.',
      })
    );
  });

  test('accepts only nonblank required strings', () => {
    expect(readRequiredString({ id: 'pay_123' }, 'id', 'test')).toBe('pay_123');

    for (const value of [undefined, null, '', '   ', [], {}, 42, true]) {
      expect(() =>
        readRequiredString({ id: value } as never, 'id', 'test')
      ).toThrow(RazorpayCustomUIError);
    }
  });

  test('distinguishes absent optional strings from malformed present fields', () => {
    expect(readOptionalString({}, 'label', 'test')).toBeUndefined();
    expect(readOptionalString({ label: 'value' }, 'label', 'test')).toBe(
      'value'
    );

    for (const value of [null, '', '   ', [], {}, 42, true]) {
      expect(() =>
        readOptionalString({ label: value } as never, 'label', 'test')
      ).toThrow(RazorpayCustomUIError);
    }
  });

  test('accepts plain required objects and rejects every other root shape', () => {
    expect(
      readRequiredObject({ data: { status: 'ok' } }, 'data', 'test')
    ).toEqual({ status: 'ok' });

    for (const value of [undefined, null, '', [], 42, true]) {
      expect(() =>
        readRequiredObject({ data: value } as never, 'data', 'test')
      ).toThrow(RazorpayCustomUIError);
      expect(() => requireJsonObject(value, 'test')).toThrow(
        RazorpayCustomUIError
      );
    }
  });
});
