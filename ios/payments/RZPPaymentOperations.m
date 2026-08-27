#import "RZPPaymentOperations.h"

#import "RZPNativeDataFilter.h"
#import "RZPPaymentEnvelope.h"
#import "../dispatch/RZPRequestReader.h"

static NSString *const RZPPaymentSubmitOperation = @"payments.submit.v1";

static void RZPExecutePaymentCallbackOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

@interface RZPPaymentCallbackHandler : NSObject <RZPRazorpayPaymentCallbackTarget>

- (instancetype)initWithSettlement:(RZPSettlement *)settlement;

@end

@implementation RZPPaymentCallbackHandler {
  RZPSettlement *_settlement;
}

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
  }
  return self;
}

- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
{
  RZPExecutePaymentCallbackOnMain(^{
    NSString *json = RZPPaymentSerializeSuccessEnvelope(paymentID, data);
    if (json == nil) {
      [self->_settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                                      message:@"Razorpay returned an invalid payment response."]];
    } else {
      [self->_settlement resolve:json];
    }
  });
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(id)data
{
  RZPExecutePaymentCallbackOnMain(^{
    BOOL cancelled = RZPPaymentCallbackIndicatesCancellation(code, description);
    NSDictionary<NSString *, id> *details = @{
      @"sdkCode" : @(code),
      @"data" : RZPFilterPublicNativeData(data),
    };
    [self->_settlement reject:[RZPNativeError
        errorWithCode:cancelled ? @"E_CANCELLED" : @"E_PAYMENT_FAILED"
              message:cancelled ? @"The payment was cancelled."
                                : @"Razorpay could not complete the payment."
              details:details]];
  });
}

@end

@interface RZPPaymentOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;

- (void)submit:(NSDictionary<NSString *, id> *)payload
    settlement:(RZPSettlement *)settlement;

@end

@implementation RZPPaymentOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _interactiveOperations = interactiveOperations;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPPaymentOperations *operations = self;
  return @{
    RZPPaymentSubmitOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [operations submit:payload settlement:settlement];
    },
  };
}

- (void)submit:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                                             message:@"The operation payload is invalid."]];
    return;
  }
  if (![self.interactiveOperations claimSettlement:settlement]) {
    return;
  }

  RZPPaymentCallbackHandler *callbackHandler =
      [[RZPPaymentCallbackHandler alloc] initWithSettlement:settlement];
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:callbackHandler];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                                delegate:delegate
                                                                 webView:webView
                                                                   error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: [RZPNativeError errorWithCode:@"E_SDK"
                                                                    message:@"The iOS SDK could not configure the payment."]];
    return;
  }
  [SDK authorize:options];
}

@end
