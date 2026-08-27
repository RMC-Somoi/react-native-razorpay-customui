import { readFileSync } from 'node:fs';

type IOSFixtureName = 'card-otp-cancel' | 'card-otp-redirect-success';

type AndroidFixtureName = 'payment-success-redacted';

export function readAndroidFixture(name: AndroidFixtureName): string {
  return readFileSync(
    new URL(
      `../../android/src/test/resources/fixtures/${name}.json`,
      import.meta.url
    ),
    'utf8'
  );
}

export function readIOSFixture(name: IOSFixtureName): string {
  return readFileSync(
    new URL(`../../ios/__tests__/Fixtures/${name}.ios.json`, import.meta.url),
    'utf8'
  );
}
