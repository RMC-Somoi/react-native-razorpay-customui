import { useState } from 'react';
import { Button, StyleSheet, Text, View } from 'react-native';
import { createRazorpayCustomUI } from 'react-native-razorpay-customui';

const razorpay = createRazorpayCustomUI({ keyId: 'rzp_test_example' });

export default function App() {
  const [result, setResult] = useState('Not checked');

  const readVersion = async () => {
    try {
      setResult(JSON.stringify(await razorpay.sdk.getVersions()));
    } catch (error) {
      setResult(error instanceof Error ? error.message : String(error));
    }
  };

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Razorpay Custom UI TurboModule</Text>
      <Text selectable>{result}</Text>
      <Button title="Read native SDK version" onPress={readVersion} />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: 16,
    padding: 24,
  },
  title: {
    fontSize: 20,
    fontWeight: '600',
  },
});
