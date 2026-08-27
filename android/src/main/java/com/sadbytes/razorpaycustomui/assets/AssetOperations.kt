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
    val lease = SDKOwner.acquireNonInteractive(keyId)
    lease.executeSynchronously(
      settlement,
      invoke = { SDK ->
        try {
          AssetLookupResult(url = lookup(SDK))
        } catch (_: Exception) {
          AssetLookupResult(error = assetFailure())
        }
      },
    ) { result ->
      if (result.error != null) {
        settlement.reject(result.error)
      } else {
        settlement.resolve(JSONObject().put("url", result.url ?: JSONObject.NULL).toString())
      }
    }
  }

  private fun assetFailure() = NativeError(
    code = "E_SDK",
    message = "Razorpay could not return the requested asset.",
  )

  private data class AssetLookupResult(
    val url: String? = null,
    val error: NativeError? = null,
  )

  companion object {
    const val OPERATION_GET_BANK_LOGO = "assets.getBankLogo.v1"
    const val OPERATION_GET_WALLET_LOGO = "assets.getWalletLogo.v1"
    const val OPERATION_GET_WALLET_SQUARE_LOGO = "assets.getWalletSquareLogo.v1"
  }
}
