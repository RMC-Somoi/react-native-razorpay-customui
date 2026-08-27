import { SafeAreaView, StatusBar, StyleSheet } from 'react-native';

import { TestConsole } from './console/TestConsole';
import { palette } from './console/theme';

export default function App() {
  return (
    <SafeAreaView style={styles.app}>
      <StatusBar backgroundColor={palette.canvas} barStyle="light-content" />
      <TestConsole />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  app: {
    backgroundColor: palette.canvas,
    flex: 1,
  },
});
