import { readFileSync } from 'node:fs';

type IOSFixtureName = 'card-otp-cancel' | 'card-otp-redirect-success';

export function readIOSFixture(name: IOSFixtureName): string {
  return readFileSync(
    new URL(`../../ios/__tests__/Fixtures/${name}.ios.json`, import.meta.url),
    'utf8'
  );
}
