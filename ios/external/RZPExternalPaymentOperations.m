#import "RZPExternalPaymentOperations.h"

#import <WebKit/WebKit.h>

#import "../dispatch/RZPRequestReader.h"
#import "../payments/RZPPaymentEnvelope.h"
#import "../sdk/RZPRazorpayPaymentDelegate.h"

static NSString *const RZPExternalSubmitOperation = @"externalPayments.submit.v1";

static RZPNativeError *RZPExternalInvalidPayload(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPExternalUnavailable(void)
{
  return [RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                               message:@"The requested external payment entity is not registered."];
}

static RZPNativeError *RZPExternalSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"The iOS SDK could not complete external payment."];
}

static RZPNativeError *RZPExternalPaymentFailed(void)
{
  return [RZPNativeError errorWithCode:@"E_PAYMENT_FAILED"
                               message:@"Razorpay external payment failed."];
}

static void RZPExternalExecuteOnMain(dispatch_block_t block)
{
  if (NSThread.isMainThread) {
    block();
  } else {
    dispatch_async(dispatch_get_main_queue(), block);
  }
}

@interface RZPExternalPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
- (instancetype)initWithSettlement:(RZPSettlement *)settlement;
@end

@implementation RZPExternalPaymentTarget {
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
  RZPExternalExecuteOnMain(^{
    NSString *json = RZPPaymentSerializeSuccessEnvelope(paymentID, data);
    if (json == nil) {
      [self->_settlement reject:RZPExternalSDKFailure()];
    } else {
      [self->_settlement resolve:json];
    }
  });
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(__unused id)data
{
  RZPExternalExecuteOnMain(^{
    [self->_settlement reject:RZPPaymentCallbackIndicatesCancellation(code, description)
                                  ? [RZPNativeError errorWithCode:@"E_CANCELLED"
                                                           message:@"The payment was cancelled."]
                                  : RZPExternalPaymentFailed()];
  });
}

@end

@interface RZPExternalPaymentOperations ()
@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;
@property (nonatomic, strong, nullable) RZPNativePluginRegistry *registry;
@end

@implementation RZPExternalPaymentOperations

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
  RZPExternalPaymentOperations *operations = self;
  return @{
    RZPExternalSubmitOperation : ^(NSDictionary<NSString *, id> *payload,
                                   RZPSettlement *settlement) {
      [operations submit:payload settlement:settlement];
    },
  };
}

- (void)submit:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  NSArray *entityIDs = payload[@"entityIds"];
  if (keyID == nil || options == nil ||
      ![entityIDs isKindOfClass:[NSArray class]] || entityIDs.count == 0) {
    [settlement reject:RZPExternalInvalidPayload()];
    return;
  }

  NSMutableArray<id> *entities = [NSMutableArray new];
  for (id entityID in entityIDs) {
    if (![entityID isKindOfClass:[NSString class]] ||
        [(NSString *)entityID
            stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet]
                .length == 0) {
      [settlement reject:RZPExternalInvalidPayload()];
      return;
    }
    id<RZPExternalPaymentEntity> entity = [self.registry externalPaymentEntityForID:entityID];
    id plugin = [entity razorpayPluginPaymentDelegate];
    if (plugin == nil) {
      [settlement reject:RZPExternalUnavailable()];
      return;
    }
    [entities addObject:plugin];
  }

  if (![self.interactiveOperations claimSettlement:settlement]) {
    return;
  }
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:
          [[RZPExternalPaymentTarget alloc] initWithSettlement:settlement]];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                                delegate:delegate
                                                                 webView:webView
                                                                   error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPExternalSDKFailure()];
    return;
  }
  @try {
    [SDK payWithExternalPaymentEntities:entities options:options];
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPExternalSDKFailure()];
  }
}

- (void)invalidate
{
  self.registry = nil;
}

@end
