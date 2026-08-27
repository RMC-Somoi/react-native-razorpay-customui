#import "RZPWalletOperations.h"

#import <WebKit/WebKit.h>

#import "../dispatch/RZPRequestReader.h"
#import "../payments/RZPPaymentEnvelope.h"
#import "../sdk/RZPRazorpayPaymentDelegate.h"

static NSString *const RZPWalletCredPayOperation = @"wallets.payWithCred.v1";
static NSString *const RZPWalletAmazonPayOperation = @"wallets.payWithAmazonPay.v1";

static RZPNativeError *RZPWalletInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPWalletSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"The iOS SDK could not complete CRED payment."];
}

static RZPNativeError *RZPWalletAmazonSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"The iOS SDK could not complete Amazon Pay payment."];
}

static RZPNativeError *RZPWalletUnavailable(void)
{
  return [RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                               message:@"The requested payment adapter is not registered."];
}

static NSString *_Nullable RZPWalletSerializePaymentEnvelope(id data)
{
  return RZPPaymentSerializeSuccessEnvelope(nil, data);
}

static void RZPWalletExecuteOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

@interface RZPWalletNoopPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
@end

@implementation RZPWalletNoopPaymentTarget
- (void)paymentDidSucceedWithID:(__unused id)paymentID data:(__unused id)data
{
}
- (void)paymentDidFailWithCode:(__unused int32_t)code
                   description:(__unused id)description
                          data:(__unused id)data
{
}
@end

@interface RZPWalletPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
- (instancetype)initWithSettlement:(RZPSettlement *)settlement SDKFailure:(RZPNativeError *)SDKFailure;
@end

@implementation RZPWalletPaymentTarget {
  RZPSettlement *_settlement;
  RZPNativeError *_SDKFailure;
}

- (instancetype)initWithSettlement:(RZPSettlement *)settlement SDKFailure:(RZPNativeError *)SDKFailure
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _SDKFailure = SDKFailure;
  }
  return self;
}

- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
{
  RZPWalletExecuteOnMain(^{
    NSString *json = RZPPaymentSerializeSuccessEnvelope(paymentID, data);
    if (json == nil) {
      [self->_settlement reject:self->_SDKFailure];
    } else {
      [self->_settlement resolve:json];
    }
  });
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(__unused id)data
{
  RZPWalletExecuteOnMain(^{
    [self->_settlement reject:RZPPaymentCallbackIndicatesCancellation(code, description)
                                  ? [RZPNativeError errorWithCode:@"E_CANCELLED"
                                                           message:@"The payment was cancelled."]
                                  : [RZPNativeError errorWithCode:@"E_PAYMENT_FAILED"
                                                           message:@"Razorpay wallet payment failed."]];
  });
}

@end

@interface RZPWalletOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;
@property (nonatomic, strong, nullable) RZPNativePluginRegistry *registry;
@property (nonatomic, assign) BOOL invalidated;

@end

@implementation RZPWalletOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
           interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
{
  return [self initWithSDKOwner:SDKOwner
          interactiveOperations:interactiveOperations
                        registry:RZPNativePluginRegistry.sharedRegistry];
}

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
           interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
                         registry:(RZPNativePluginRegistry *)registry
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _interactiveOperations = interactiveOperations;
    _registry = registry;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPWalletOperations *operations = self;
  return @{
    RZPWalletCredPayOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [operations payWithCred:payload settlement:settlement];
    },
    RZPWalletAmazonPayOperation : ^(NSDictionary<NSString *, id> *payload,
                                    RZPSettlement *settlement) {
      [operations payWithAmazonPay:payload settlement:settlement];
    },
  };
}

- (void)payWithCred:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:RZPWalletInvalidPayloadError()];
    return;
  }
  if (![self.interactiveOperations claimSettlement:settlement]) {
    return;
  }

  RZPWalletNoopPaymentTarget *target = [RZPWalletNoopPaymentTarget new];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:target];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                                delegate:delegate
                                                                 webView:webView
                                                                   error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPWalletSDKFailure()];
    return;
  }

  @try {
    [SDK payWithCred:options
             success:^(id data) {
               RZPWalletExecuteOnMain(^{
                 NSString *json = RZPWalletSerializePaymentEnvelope(data);
                 if (json == nil) {
                   [settlement reject:RZPWalletSDKFailure()];
                 } else {
                   [settlement resolve:json];
                 }
               });
             }
             failure:^(id message) {
               (void)message;
               RZPWalletExecuteOnMain(^{
                 [settlement reject:[RZPNativeError
                                      errorWithCode:@"E_PAYMENT_FAILED"
                                            message:@"Razorpay CRED payment failed."]];
               });
             }];
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPWalletSDKFailure()];
  }
}

- (void)payWithAmazonPay:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:RZPWalletInvalidPayloadError()];
    return;
  }
  id<RZPAmazonPayAdapter> adapter = [self.registry amazonPayAdapter];
  id amazonPayPlugin = [adapter razorpayAmazonPayPlugin];
  if (amazonPayPlugin == nil) {
    [settlement reject:RZPWalletUnavailable()];
    return;
  }
  if (![self.interactiveOperations claimSettlement:settlement]) {
    return;
  }
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:
          [[RZPWalletPaymentTarget alloc] initWithSettlement:settlement
                                                  SDKFailure:RZPWalletAmazonSDKFailure()]];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                                delegate:delegate
                                                                 webView:webView
                                                        amazonPayPlugin:amazonPayPlugin
                                                                   error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPWalletAmazonSDKFailure()];
    return;
  }
  @try {
    [SDK authorize:options];
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPWalletAmazonSDKFailure()];
  }
}

- (void)invalidate
{
  if (self.invalidated) {
    return;
  }
  self.invalidated = YES;
  self.registry = nil;
}

@end
