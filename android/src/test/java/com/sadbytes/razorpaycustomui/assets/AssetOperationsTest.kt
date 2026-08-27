package com.sadbytes.razorpaycustomui.assets

import android.app.Activity
import com.sadbytes.razorpaycustomui.dispatch.OperationDispatcher
import com.sadbytes.razorpaycustomui.dispatch.RecordingTarget
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.sdk.CardValidationResult
import com.sadbytes.razorpaycustomui.sdk.PaymentMethodsResult
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdk
import com.sadbytes.razorpaycustomui.sdk.RazorpaySdkFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class AssetOperationsTest {
  @Test
  fun `bank logo returns url envelope`() {
    val SDK = FakeAssetSdk().apply { bankUrl = "https://cdn.example/hdfc.png" }
    val target = dispatch(
      AssetOperations.OPERATION_GET_BANK_LOGO,
      """{"keyId":"rzp_test_key","bankCode":"HDFC"}""",
      SDK,
    )

    val value = JSONObject(target.value!!)
    assertEquals("https://cdn.example/hdfc.png", value.getString("url"))
    assertEquals("HDFC", SDK.bank)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `wallet logo returns null url when SDK has no asset`() {
    val SDK = FakeAssetSdk()
    val target = dispatch(
      AssetOperations.OPERATION_GET_WALLET_LOGO,
      """{"keyId":"rzp_test_key","walletName":"unknown"}""",
      SDK,
    )

    val value = JSONObject(target.value!!)
    assertTrue(value.isNull("url"))
    assertEquals("unknown", SDK.wallet)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `wallet square logo returns url envelope`() {
    val SDK = FakeAssetSdk().apply { walletSquareUrl = "https://cdn.example/payzapp-square.png" }
    val target = dispatch(
      AssetOperations.OPERATION_GET_WALLET_SQUARE_LOGO,
      """{"keyId":"rzp_test_key","walletName":"payzapp"}""",
      SDK,
    )

    val value = JSONObject(target.value!!)
    assertEquals("https://cdn.example/payzapp-square.png", value.getString("url"))
    assertEquals("payzapp", SDK.wallet)
    assertEquals(1, SDK.releaseCount)
  }

  @Test
  fun `asset operations reject legacy field names`() {
    val bankSDK = FakeAssetSdk()
    val bankTarget = dispatch(
      AssetOperations.OPERATION_GET_BANK_LOGO,
      """{"keyId":"rzp_test_key","bank":"HDFC"}""",
      bankSDK,
    )
    val walletSDK = FakeAssetSdk()
    val walletTarget = dispatch(
      AssetOperations.OPERATION_GET_WALLET_LOGO,
      """{"keyId":"rzp_test_key","wallet":"payzapp"}""",
      walletSDK,
    )

    assertEquals("E_INVALID_ARGUMENT", bankTarget.error?.code)
    assertEquals(0, bankSDK.releaseCount)
    assertEquals("E_INVALID_ARGUMENT", walletTarget.error?.code)
    assertEquals(0, walletSDK.releaseCount)
  }

  private fun dispatch(
    operation: String,
    payload: String,
    SDK: FakeAssetSdk,
  ): RecordingTarget {
    val activity = mock(Activity::class.java).also {
      `when`(it.isFinishing).thenReturn(false)
      `when`(it.isDestroyed).thenReturn(false)
    }
    val owner = RazorpaySdkOwner({ activity }, RazorpaySdkFactory { _, _ -> SDK })
    val target = RecordingTarget()
    OperationDispatcher(AssetOperations(owner).handlers()).dispatch(operation, payload, target)
    return target
  }
}

private class FakeAssetSdk : RazorpaySdk {
  var bank: String? = null
  var wallet: String? = null
  var bankUrl: String? = null
  var walletUrl: String? = null
  var walletSquareUrl: String? = null
  var releaseCount = 0

  override fun changeKeyId(keyId: String) = Unit

  override fun getPaymentMethods(options: JSONObject?, result: PaymentMethodsResult) = Unit

  override fun validateCard(cardNumber: String): CardValidationResult =
    CardValidationResult(false, null, null)

  override fun getBankLogoUrl(bank: String): String? {
    this.bank = bank
    return bankUrl
  }

  override fun getWalletLogoUrl(wallet: String): String? {
    this.wallet = wallet
    return walletUrl
  }

  override fun getWalletSquareLogoUrl(wallet: String): String? {
    this.wallet = wallet
    return walletSquareUrl
  }

  override fun release() {
    releaseCount += 1
  }
}
