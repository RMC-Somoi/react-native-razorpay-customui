import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { ActionButton, Field, Note, Panel } from './ConsoleControls';
import { palette, spacing } from './theme';
import { useTestConsole } from './useTestConsole';

export function TestConsole() {
  const { actions, fields, selectUpiApp, setFields, state } = useTestConsole();
  const busy = state.busyAction !== undefined;
  const isBusy = (action: string) => state.busyAction === action;

  return (
    <ScrollView
      contentContainerStyle={styles.content}
      keyboardShouldPersistTaps="handled"
    >
      <View style={styles.masthead}>
        <View style={styles.liveMark} />
        <Text style={styles.eyebrow}>TEST MODE / NATIVE BOUNDARY</Text>
        <Text accessibilityRole="header" style={styles.title}>
          Payment test console
        </Text>
        <Text style={styles.subtitle}>
          Run one public API operation at a time. This app never treats a native
          callback as proof of payment.
        </Text>
      </View>

      <View
        accessibilityLiveRegion="polite"
        accessibilityRole="summary"
        style={[styles.result, styles[`result_${state.result.tone}`]]}
      >
        <Text style={styles.resultLabel}>
          {busy ? 'OPERATION ACTIVE' : 'LAST RESULT'}
        </Text>
        <Text style={styles.resultTitle}>{state.result.title}</Text>
        <Text style={styles.resultDetail}>{state.result.detail}</Text>
      </View>

      <Panel index="01" title="Test fixtures">
        <Field
          accessibilityHint="Enter a publishable Razorpay test Key ID. Never enter a Key Secret."
          label="Test Key ID"
          onChangeText={setFields.keyId}
          placeholder="rzp_test_..."
          value={fields.keyId}
        />
        <Field
          accessibilityHint="Enter the HTTPS endpoint that creates a test order on your server."
          label="Order endpoint"
          onChangeText={setFields.backendUrl}
          placeholder="https://test.example.com/orders"
          value={fields.backendUrl}
        />
        <Field
          accessibilityHint="Enter an existing test order ID created by your server, or fetch one below."
          label="Server order ID"
          onChangeText={setFields.orderId}
          placeholder="order_..."
          value={fields.orderId}
        />
        <Field
          accessibilityHint="Enter a positive integer in currency subunits. One hundred means one rupee."
          label="Amount in paise"
          onChangeText={setFields.amount}
          placeholder="100"
          value={fields.amount}
        />
        <ActionButton
          busy={isBusy('test order request')}
          disabled={busy}
          hint="Creates a test order through the configured backend and loads only its order ID."
          label="Fetch test order"
          onPress={actions.fetchOrder}
          tone="primary"
        />
        <Note>
          The app may contain a test Key ID. It must never contain a Key Secret.
          The backend owns order creation and payment verification.
        </Note>
      </Panel>

      <Panel index="02" title="Discovery and validation">
        <View style={styles.actionGrid}>
          <ActionButton
            busy={isBusy('SDK versions')}
            disabled={busy}
            hint="Reads the pinned Custom UI and Core SDK versions."
            label="Read SDK versions"
            onPress={actions.versions}
          />
          <ActionButton
            busy={isBusy('payment methods')}
            disabled={busy}
            hint="Discovers payment method groups for INR. Raw SDK data stays hidden."
            label="Discover methods"
            onPress={actions.paymentMethods}
          />
          <ActionButton
            busy={isBusy('card metadata')}
            disabled={busy}
            hint="Validates the documented Razorpay test Visa card without displaying its full number."
            label="Validate test card"
            onPress={actions.validateCard}
          />
          <ActionButton
            busy={isBusy('UPI app discovery')}
            disabled={busy}
            hint="Discovers supported UPI apps installed on this device."
            label="Discover UPI apps"
            onPress={actions.upiApps}
          />
        </View>
        <Field
          accessibilityHint="Enter a test VPA. The value is masked and never included in results or logs."
          label="Test VPA"
          onChangeText={setFields.vpa}
          placeholder="masked while typing"
          secureTextEntry
          value={fields.vpa}
        />
        <ActionButton
          busy={isBusy('VPA validation')}
          disabled={busy}
          hint="Asks the native SDK whether the supplied test VPA is valid."
          label="Validate VPA"
          onPress={actions.validateVpa}
        />
      </Panel>

      <Panel index="03" title="UPI intent">
        <Note>
          Select an identifier returned by public UPI discovery. iOS returns a
          shortcode in the same packageName field.
        </Note>
        <View style={styles.appList}>
          {state.upiApps.length === 0 ? (
            <Text style={styles.empty}>Run UPI app discovery first.</Text>
          ) : (
            state.upiApps.map((app, index) => {
              const identifier = app.packageName;
              const selected = identifier === state.selectedUpiApp;
              return (
                <Pressable
                  accessibilityHint={
                    identifier
                      ? 'Selects this app for the next UPI intent.'
                      : 'This discovery result has no usable submission identifier.'
                  }
                  accessibilityLabel={`${app.name} UPI app`}
                  accessibilityRole="radio"
                  accessibilityState={{
                    checked: selected,
                    disabled: !identifier,
                  }}
                  disabled={!identifier || busy}
                  key={`${identifier ?? app.name}-${index}`}
                  onPress={() => identifier && selectUpiApp(identifier)}
                  style={[
                    styles.appChoice,
                    selected && styles.appChoiceSelected,
                    !identifier && styles.appChoiceDisabled,
                  ]}
                >
                  <Text style={styles.appName}>{app.name}</Text>
                  <Text style={styles.appState}>
                    {selected ? 'SELECTED' : identifier ? 'READY' : 'NO ID'}
                  </Text>
                </Pressable>
              );
            })
          )}
        </View>
        <ActionButton
          busy={isBusy('UPI intent')}
          disabled={busy || !state.selectedUpiApp || !fields.orderId.trim()}
          hint="Starts a test-mode UPI intent with the selected app."
          label="Submit UPI intent"
          onPress={actions.submitUpiIntent}
          tone="primary"
        />
      </Panel>

      <Panel index="04" title="Native card OTP">
        <Note>
          Uses the masked Razorpay test Visa ending 1111. Native OTP
          availability and callback order vary by platform and issuer fixture.
        </Note>
        <ActionButton
          busy={isBusy('OTP eligibility')}
          disabled={busy || !fields.orderId.trim()}
          hint="Starts native OTP eligibility with the server order and documented test card."
          label="Check OTP eligibility"
          onPress={actions.otpEligibility}
          tone="primary"
        />
        <View style={styles.actionGrid}>
          <ActionButton
            busy={isBusy('OTP data')}
            disabled={busy || !state.otpFlowActive}
            hint="Requests the next native OTP data step after eligibility."
            label="Request OTP data"
            onPress={actions.otpData}
          />
          <ActionButton
            busy={isBusy('OTP resend')}
            disabled={busy || !state.otpFlowActive}
            hint="Requests a new OTP in the active native flow."
            label="Resend OTP"
            onPress={actions.otpResend}
          />
          <ActionButton
            busy={isBusy('OTP redirect')}
            disabled={busy || !state.otpFlowActive}
            hint="Continues through the issuer redirect path when the SDK permits it."
            label="Issuer redirect"
            onPress={actions.otpRedirect}
          />
          <ActionButton
            busy={isBusy('OTP cancel')}
            disabled={busy || !state.otpFlowActive}
            hint="Cancels the active native OTP flow and clears the OTP input."
            label="Cancel OTP flow"
            onPress={actions.otpCancel}
            tone="danger"
          />
        </View>
        <Field
          accessibilityHint="Enter a test OTP. It is masked and cleared after submit or cancel."
          label="Test OTP"
          onChangeText={setFields.otp}
          placeholder="masked while typing"
          secureTextEntry
          value={fields.otp}
        />
        <ActionButton
          busy={isBusy('OTP submit')}
          disabled={busy || !state.otpFlowActive || !fields.otp.trim()}
          hint="Submits the masked OTP to the active native flow."
          label="Submit OTP"
          onPress={actions.otpSubmit}
          tone="primary"
        />
      </Panel>

      <Panel index="05" title="Extended probes">
        <ActionButton
          busy={isBusy('recommendations')}
          disabled={busy}
          hint="Requests SDK recommendations without displaying raw preference data."
          label="Probe recommendations"
          onPress={actions.recommendations}
        />
        <Field
          accessibilityHint="Enter a server-created test subscription ID."
          label="Test subscription ID"
          onChangeText={setFields.subscriptionId}
          placeholder="sub_..."
          value={fields.subscriptionId}
        />
        <ActionButton
          busy={isBusy('subscription amount')}
          disabled={busy || !fields.subscriptionId.trim()}
          hint="Reads the amount for the server-created test subscription."
          label="Probe subscription"
          onPress={actions.subscriptionAmount}
        />
        <ActionButton
          busy={isBusy('CRED availability')}
          disabled={busy}
          hint="Checks CRED installation where the public platform adapter supports it."
          label="Probe CRED"
          onPress={actions.credAvailability}
        />
        <ActionButton
          busy={isBusy('Amazon Pay adapter')}
          disabled={busy || !fields.orderId.trim()}
          hint="Invokes the host-gated Amazon Pay test flow. Missing adapters report E unavailable."
          label="Probe Amazon Pay adapter"
          onPress={actions.amazonPay}
        />
        <Field
          accessibilityHint="Enter a short-lived test UPI Turbo session token. It is masked and cleared after initialization."
          label="UPI Turbo session token"
          onChangeText={setFields.sessionToken}
          placeholder="masked while typing"
          secureTextEntry
          value={fields.sessionToken}
        />
        <ActionButton
          busy={isBusy('UPI Turbo adapter')}
          disabled={busy || !fields.sessionToken.trim()}
          hint="Initializes UPI Turbo through a registered host adapter."
          label="Probe UPI Turbo adapter"
          onPress={actions.upiTurbo}
        />
        <Note>
          E_UNAVAILABLE is expected when a platform method or host adapter is
          absent. The package does not switch to hosted Checkout.
        </Note>
      </Panel>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  actionGrid: { gap: spacing.sm },
  appChoice: {
    alignItems: 'center',
    backgroundColor: palette.canvas,
    borderColor: palette.line,
    borderWidth: 1,
    flexDirection: 'row',
    justifyContent: 'space-between',
    minHeight: 46,
    paddingHorizontal: spacing.sm,
  },
  appChoiceDisabled: { opacity: 0.4 },
  appChoiceSelected: { borderColor: palette.signal },
  appList: { gap: spacing.xs },
  appName: { color: palette.text, fontSize: 14, fontWeight: '700' },
  appState: {
    color: palette.signal,
    fontFamily: 'monospace',
    fontSize: 10,
    letterSpacing: 1,
  },
  content: {
    gap: spacing.md,
    padding: spacing.md,
    paddingBottom: 80,
  },
  empty: { color: palette.muted, fontFamily: 'monospace', fontSize: 12 },
  eyebrow: {
    color: palette.signal,
    fontFamily: 'monospace',
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 1.4,
  },
  liveMark: { backgroundColor: palette.signal, height: 4, width: 44 },
  masthead: {
    gap: spacing.sm,
    paddingBottom: spacing.sm,
    paddingTop: spacing.lg,
  },
  result: { borderLeftWidth: 4, gap: spacing.xs, padding: spacing.md },
  resultDetail: { color: palette.muted, fontSize: 13, lineHeight: 19 },
  result_error: { backgroundColor: '#2b1714', borderLeftColor: palette.danger },
  result_idle: {
    backgroundColor: palette.panelRaised,
    borderLeftColor: palette.line,
  },
  result_running: {
    backgroundColor: '#293011',
    borderLeftColor: palette.signal,
  },
  result_success: {
    backgroundColor: '#17251a',
    borderLeftColor: palette.success,
  },
  result_warning: {
    backgroundColor: '#2c2415',
    borderLeftColor: palette.warning,
  },
  resultLabel: {
    color: palette.muted,
    fontFamily: 'monospace',
    fontSize: 10,
    fontWeight: '700',
    letterSpacing: 1.2,
  },
  resultTitle: { color: palette.text, fontSize: 17, fontWeight: '800' },
  subtitle: {
    color: palette.muted,
    fontSize: 15,
    lineHeight: 22,
    maxWidth: 560,
  },
  title: {
    color: palette.text,
    fontSize: 32,
    fontWeight: '900',
    letterSpacing: -0.8,
    lineHeight: 36,
  },
});
