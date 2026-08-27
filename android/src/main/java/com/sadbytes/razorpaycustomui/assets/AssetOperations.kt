package com.sadbytes.razorpaycustomui.assets

import com.sadbytes.razorpaycustomui.dispatch.OperationHandler
import com.sadbytes.razorpaycustomui.dispatch.OperationPayload
import com.sadbytes.razorpaycustomui.lifecycle.NativeError
import com.sadbytes.razorpaycustomui.lifecycle.RazorpaySdkOwner
import com.sadbytes.razorpaycustomui.lifecycle.Settlement
import org.json.JSONObject

class AssetOperations(
  private val SDKOwner: RazorpaySdkOwner,
) {
  fun handlers(): Map<String, OperationHandler> = mapOf(
    OPERATION_GET_BANK_LOGO to OperationHandler(::getBankLogo),
    OPERATION_GET_WALLET_LOGO to OperationHandler(::getWalletLogo),
    OPERATION_GET_WALLET_SQUARE_LOGO to OperationHandler(::getWalletSquareLogo),
  )

  private fun getBankLogo(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val bank = OperationPayload.requireNonBlankString(payload, "bankCode")
    settleLogo(settlement, keyId) { it.getBankLogoUrl(bank) }
  }

  private fun getWalletLogo(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val wallet = OperationPayload.requireNonBlankString(payload, "walletName")
    settleLogo(settlement, keyId) { it.getWalletLogoUrl(wallet) }
  }

  private fun getWalletSquareLogo(payload: JSONObject, settlement: Settlement) {
    val keyId = OperationPayload.requireNonBlankString(payload, "keyId")
    val wallet = OperationPayload.requireNonBlankString(payload, "walletName")
    settleLogo(settlement, keyId) { it.getWalletSquareLogoUrl(wallet) }
  }

  private fun settleLogo(
    settlement: Settlement,
    keyId: String,
    lookup: (com.sadbytes.razorpaycustomui.sdk.RazorpaySdk) -> String?,
  ) {
    val SDK = SDKOwner.acquireNonInteractive(keyId)
    try {
      val url = lookup(SDK)
      settlement.resolve(JSONObject().put("url", url ?: JSONObject.NULL).toString())
    } catch (_: Exception) {
      settlement.reject(
        NativeError(
          code = "E_SDK",
          message = "Razorpay could not return the requested asset.",
        ),
      )
    } finally {
      SDK.releaseSafely()
    }
  }

  companion object {
    const val OPERATION_GET_BANK_LOGO = "assets.getBankLogo.v1"
    const val OPERATION_GET_WALLET_LOGO = "assets.getWalletLogo.v1"
    const val OPERATION_GET_WALLET_SQUARE_LOGO = "assets.getWalletSquareLogo.v1"
  }
}

private fun com.sadbytes.razorpaycustomui.sdk.RazorpaySdk.releaseSafely() {
  try {
    release()
  } catch (_: Exception) {
    // Drop the operation's reference even when best-effort SDK reset fails.
  }
}
