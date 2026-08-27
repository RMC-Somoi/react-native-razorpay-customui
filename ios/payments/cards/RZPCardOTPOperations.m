#import "RZPCardOTPOperations.h"

#import <WebKit/WebKit.h>

#import "../RZPNativeDataFilter.h"
#import "../RZPPaymentEnvelope.h"
#import "../../dispatch/RZPRequestReader.h"
#import "../../sdk/RZPRazorpayPaymentDelegate.h"

static NSString *const RZPCardOTPCheckEligibilityOperation = @"cards.otp.checkEligibility.v1";
static NSString *const RZPCardOTPGetDataOperation = @"cards.otp.getData.v1";
static NSString *const RZPCardOTPSubmitOperation = @"cards.otp.submit.v1";
static NSString *const RZPCardOTPResendOperation = @"cards.otp.resend.v1";
static NSString *const RZPCardOTPRedirectOperation = @"cards.otp.redirect.v1";
static NSString *const RZPCardOTPCancelOperation = @"cards.otp.cancel.v1";

typedef NS_ENUM(NSInteger, RZPCardOTPState) {
  RZPCardOTPStateIdle,
  RZPCardOTPStateCheckingEligibility,
  RZPCardOTPStateEligible,
  RZPCardOTPStateGettingData,
  RZPCardOTPStateOTPReady,
  RZPCardOTPStateResending,
  RZPCardOTPStateSubmitting,
  RZPCardOTPStateRedirecting,
  RZPCardOTPStateFinishing,
};

static void RZPExecuteCardOTPCallbackOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

static RZPNativeError *RZPCardOTPInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPCardOTPInvalidStateError(NSString *message)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_STATE" message:message];
}

static NSString *_Nullable RZPSerializeCardOTPEnvelope(NSDictionary<NSString *, id> *envelope)
{
  if (![NSJSONSerialization isValidJSONObject:envelope]) {
    return nil;
  }
  NSError *error = nil;
  NSData *data = [NSJSONSerialization dataWithJSONObject:envelope options:0 error:&error];
  if (data == nil || error != nil) {
    return nil;
  }
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

@class RZPCardOTPStateMachine;

@interface RZPCardOTPFlowSettlementTarget : NSObject <RZPSettlementTarget>

- (instancetype)initWithStateMachine:(RZPCardOTPStateMachine *)stateMachine
                               flowID:(NSObject *)flowID;
@property (nonatomic, strong, nullable, readonly) RZPNativeError *error;

@end

@interface RZPCardOTPStateMachine : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations;
- (void)checkEligibility:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)getData:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)submit:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)resend:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)redirect:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)cancel:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement;
- (void)flowSettlementDidResolveForFlowID:(NSObject *)flowID;
- (void)flowSettlementDidReject:(RZPNativeError *)error flowID:(NSObject *)flowID;
- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
                         flowID:(NSObject *)flowID
                     terminalID:(NSObject *)terminalID;
- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(id)data
                        flowID:(NSObject *)flowID
                    terminalID:(NSObject *)terminalID;
- (void)finishFlow;
- (void)finishFlowWithTerminalError:(RZPNativeError *)error;
- (void)resetFlow;
- (void)resolve:(RZPSettlement *)settlement envelope:(NSDictionary<NSString *, id> *)envelope;

@end

@interface RZPCardOTPPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
- (instancetype)initWithStateMachine:(RZPCardOTPStateMachine *)stateMachine
                              flowID:(NSObject *)flowID
                          terminalID:(NSObject *)terminalID;
@end

@interface RZPCardOTPNoopPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
@end

@interface RZPCardOTPStateMachine ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;
@property (nonatomic, assign) RZPCardOTPState state;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> SDK;
@property (nonatomic, strong, nullable) RZPSettlement *flowSettlement;
@property (nonatomic, strong, nullable) RZPSettlement *stepSettlement;
@property (nonatomic, strong, nullable) RZPSettlement *terminalSettlement;
@property (nonatomic, strong, nullable) NSObject *activeFlowID;
@property (nonatomic, strong, nullable) NSObject *activeStepID;
@property (nonatomic, strong, nullable) NSObject *activeTerminalID;

@end

@implementation RZPCardOTPFlowSettlementTarget {
  __weak RZPCardOTPStateMachine *_stateMachine;
  NSObject *_flowID;
  RZPNativeError *_error;
}

- (instancetype)initWithStateMachine:(RZPCardOTPStateMachine *)stateMachine
                               flowID:(NSObject *)flowID
{
  self = [super init];
  if (self != nil) {
    _stateMachine = stateMachine;
    _flowID = flowID;
  }
  return self;
}

- (void)resolve:(__unused NSString *)value
{
  [_stateMachine flowSettlementDidResolveForFlowID:_flowID];
}

- (RZPNativeError *)error
{
  return _error;
}

- (void)reject:(RZPNativeError *)error
{
  _error = error;
  [_stateMachine flowSettlementDidReject:error flowID:_flowID];
}

@end


@implementation RZPCardOTPNoopPaymentTarget
- (void)paymentDidSucceedWithID:(__unused id)paymentID data:(__unused id)data
{
}
- (void)paymentDidFailWithCode:(__unused int32_t)code
                   description:(__unused id)description
                          data:(__unused id)data
{
}
@end


@implementation RZPCardOTPPaymentTarget {
  __weak RZPCardOTPStateMachine *_stateMachine;
  NSObject *_flowID;
  NSObject *_terminalID;
}

- (instancetype)initWithStateMachine:(RZPCardOTPStateMachine *)stateMachine
                              flowID:(NSObject *)flowID
                          terminalID:(NSObject *)terminalID
{
  self = [super init];
  if (self != nil) {
    _stateMachine = stateMachine;
    _flowID = flowID;
    _terminalID = terminalID;
  }
  return self;
}

- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
{
  [_stateMachine paymentDidSucceedWithID:paymentID
                                    data:data
                                  flowID:_flowID
                              terminalID:_terminalID];
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(id)data
{
  [_stateMachine paymentDidFailWithCode:code
                            description:description
                                   data:data
                                 flowID:_flowID
                             terminalID:_terminalID];
}

@end

@implementation RZPCardOTPStateMachine

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _interactiveOperations = interactiveOperations;
    _state = RZPCardOTPStateIdle;
  }
  return self;
}

- (void)checkEligibility:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:RZPCardOTPInvalidPayloadError()];
    return;
  }
  if (self.state != RZPCardOTPStateIdle) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_BUSY"
                                             message:@"Another interactive payment is already active."]];
    return;
  }

  NSObject *flowID = [NSObject new];
  RZPCardOTPFlowSettlementTarget *flowTarget =
      [[RZPCardOTPFlowSettlementTarget alloc] initWithStateMachine:self flowID:flowID];
  RZPSettlement *flowSettlement = [RZPSettlement onceWithTarget:flowTarget];
  if (![self.interactiveOperations claimSettlement:flowSettlement]) {
    [settlement reject:flowTarget.error ?: [RZPNativeError
                                             errorWithCode:@"E_BUSY"
                                                   message:@"Another interactive payment is already active."]];
    return;
  }

  self.state = RZPCardOTPStateCheckingEligibility;
  self.activeFlowID = flowID;
  NSObject *stepID = [NSObject new];
  self.activeStepID = stepID;
  self.flowSettlement = flowSettlement;
  self.stepSettlement = settlement;
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:[RZPCardOTPNoopPaymentTarget new]];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  self.SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                  delegate:delegate
                                                   webView:webView
                                                     error:&acquisitionError];
  if (self.SDK == nil) {
    self.stepSettlement = nil;
    [settlement reject:acquisitionError ?: [RZPNativeError errorWithCode:@"E_SDK"
                                                                  message:@"The iOS SDK could not configure the operation."]];
    [flowSettlement resolve:@"{}"];
    return;
  }

  @try {
    [self.SDK getCardFlowsWithOptions:options
                             callback:^(BOOL isEligible) {
                               RZPExecuteCardOTPCallbackOnMain(^{
                                 if (self.activeFlowID != flowID ||
                                     self.activeStepID != stepID ||
                                     self.state != RZPCardOTPStateCheckingEligibility) {
                                   return;
                                 }
                                 self.activeStepID = nil;
                                 self.stepSettlement = nil;
                                 if (isEligible) {
                                   self.state = RZPCardOTPStateEligible;
                                   [self resolve:settlement envelope:@{ @"eligible" : @YES }];
                                 } else {
                                   [self resolve:settlement envelope:@{ @"eligible" : @NO }];
                                   [self finishFlow];
                                 }
                               });
                             }];
  } @catch (__unused NSException *exception) {
    if (self.activeFlowID != flowID || self.activeStepID != stepID ||
        self.state != RZPCardOTPStateCheckingEligibility) {
      return;
    }
    self.activeStepID = nil;
    self.stepSettlement = nil;
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay could not return card OTP eligibility."]];
    [flowSettlement resolve:@"{}"];
  }
}

- (void)getData:(__unused NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  if (self.state != RZPCardOTPStateEligible && self.state != RZPCardOTPStateOTPReady) {
    [settlement reject:RZPCardOTPInvalidStateError(@"Card OTP data is not available in the current flow state.")];
    return;
  }
  self.state = RZPCardOTPStateGettingData;
  NSObject *flowID = self.activeFlowID;
  NSObject *stepID = [NSObject new];
  self.activeStepID = stepID;
  self.stepSettlement = settlement;
  @try {
    [self.SDK getCardOTPDataWithResponse:^(BOOL isAvailable) {
      RZPExecuteCardOTPCallbackOnMain(^{
        if (self.activeFlowID != flowID || self.activeStepID != stepID ||
            self.state != RZPCardOTPStateGettingData) {
          return;
        }
        self.activeStepID = nil;
        self.stepSettlement = nil;
        self.state = isAvailable ? RZPCardOTPStateOTPReady : RZPCardOTPStateEligible;
        [self resolve:settlement envelope:@{ @"available" : @(isAvailable) }];
      });
    }];
  } @catch (__unused NSException *exception) {
    if (self.activeFlowID != flowID || self.activeStepID != stepID ||
        self.state != RZPCardOTPStateGettingData) {
      return;
    }
    self.activeStepID = nil;
    self.stepSettlement = nil;
    self.state = RZPCardOTPStateEligible;
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay could not return card OTP data."]];
  }
}

- (void)submit:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *OTP = RZPRequestRequiredNonBlankString(payload, @"otp");
  if (OTP == nil) {
    [settlement reject:RZPCardOTPInvalidPayloadError()];
    return;
  }
  if (self.state != RZPCardOTPStateOTPReady) {
    [settlement reject:RZPCardOTPInvalidStateError(@"Card OTP cannot be submitted in the current flow state.")];
    return;
  }

  self.state = RZPCardOTPStateSubmitting;
  NSObject *flowID = self.activeFlowID;
  NSObject *terminalID = [NSObject new];
  self.activeTerminalID = terminalID;
  self.terminalSettlement = settlement;
  @try {
    RZPCardOTPPaymentTarget *target = [[RZPCardOTPPaymentTarget alloc]
        initWithStateMachine:self
        flowID:flowID
        terminalID:terminalID];
    [self.SDK setPaymentDelegate:[[RZPRazorpayPaymentDelegate alloc] initWithTarget:target]];
    [self.SDK submitOTP:OTP];
  } @catch (__unused NSException *exception) {
    if (self.activeFlowID != flowID || self.activeTerminalID != terminalID ||
        self.state != RZPCardOTPStateSubmitting) {
      return;
    }
    self.activeTerminalID = nil;
    self.terminalSettlement = nil;
    self.state = RZPCardOTPStateOTPReady;
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay could not submit the card OTP."]];
  }
}

- (void)resend:(__unused NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  if (self.state != RZPCardOTPStateOTPReady) {
    [settlement reject:RZPCardOTPInvalidStateError(@"Card OTP cannot be resent in the current flow state.")];
    return;
  }
  self.state = RZPCardOTPStateResending;
  NSObject *flowID = self.activeFlowID;
  NSObject *stepID = [NSObject new];
  self.activeStepID = stepID;
  self.stepSettlement = settlement;
  @try {
    [self.SDK resendOTPWithResponse:^(BOOL didResend) {
      RZPExecuteCardOTPCallbackOnMain(^{
        if (self.activeFlowID != flowID || self.activeStepID != stepID ||
            self.state != RZPCardOTPStateResending) {
          return;
        }
        self.activeStepID = nil;
        self.stepSettlement = nil;
        self.state = RZPCardOTPStateOTPReady;
        [self resolve:settlement envelope:@{ @"resent" : @(didResend) }];
      });
    }];
  } @catch (__unused NSException *exception) {
    if (self.activeFlowID != flowID || self.activeStepID != stepID ||
        self.state != RZPCardOTPStateResending) {
      return;
    }
    self.activeStepID = nil;
    self.stepSettlement = nil;
    self.state = RZPCardOTPStateOTPReady;
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay could not resend the card OTP."]];
  }
}

- (void)redirect:(__unused NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  if (self.state != RZPCardOTPStateEligible && self.state != RZPCardOTPStateOTPReady) {
    [settlement reject:RZPCardOTPInvalidStateError(@"Card OTP redirect is not available in the current flow state.")];
    return;
  }

  self.state = RZPCardOTPStateRedirecting;
  NSObject *flowID = self.activeFlowID;
  NSObject *terminalID = [NSObject new];
  self.activeTerminalID = terminalID;
  self.terminalSettlement = settlement;
  @try {
    RZPCardOTPPaymentTarget *target = [[RZPCardOTPPaymentTarget alloc]
        initWithStateMachine:self
        flowID:flowID
        terminalID:terminalID];
    [self.SDK setPaymentDelegate:[[RZPRazorpayPaymentDelegate alloc] initWithTarget:target]];
    [self.SDK redirectToBankPage];
  } @catch (__unused NSException *exception) {
    if (self.activeFlowID != flowID || self.activeTerminalID != terminalID ||
        self.state != RZPCardOTPStateRedirecting) {
      return;
    }
    self.activeTerminalID = nil;
    self.terminalSettlement = nil;
    self.state = RZPCardOTPStateOTPReady;
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay could not redirect to the bank page."]];
  }
}

- (void)cancel:(__unused NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  if (self.state == RZPCardOTPStateIdle || self.flowSettlement == nil) {
    [settlement reject:RZPCardOTPInvalidStateError(@"There is no active card OTP flow to cancel.")];
    return;
  }

  @try {
    [self.SDK userCancelledPayment];
  } @catch (__unused NSException *exception) {
    // Cancellation must continue even if the SDK's best-effort notification fails.
  }
  [self resolve:settlement envelope:@{ @"cancelled" : @YES }];
  [self finishFlowWithTerminalError:[RZPNativeError errorWithCode:@"E_CANCELLED"
                                                          message:@"The card OTP flow was cancelled."]];
}

- (void)paymentDidSucceedWithID:(id)paymentID
                           data:(id)data
                         flowID:(NSObject *)flowID
                     terminalID:(NSObject *)terminalID
{
  RZPExecuteCardOTPCallbackOnMain(^{
    if (self.activeFlowID != flowID || self.activeTerminalID != terminalID) {
      return;
    }
    RZPSettlement *settlement = self.terminalSettlement;
    if (settlement == nil) {
      return;
    }
    NSString *json = RZPPaymentSerializeSuccessEnvelope(paymentID, data);
    if (json == nil) {
      [self finishFlowWithTerminalError:[RZPNativeError errorWithCode:@"E_SDK"
                                                              message:@"Razorpay returned an invalid payment response."]];
    } else {
      self.activeTerminalID = nil;
      self.terminalSettlement = nil;
      [settlement resolve:json];
      [self finishFlow];
    }
  });
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(id)data
                        flowID:(NSObject *)flowID
                    terminalID:(NSObject *)terminalID
{
  RZPExecuteCardOTPCallbackOnMain(^{
    if (self.activeFlowID != flowID || self.activeTerminalID != terminalID) {
      return;
    }
    self.activeTerminalID = nil;
    BOOL cancelled = RZPPaymentCallbackIndicatesCancellation(code, description);
    NSDictionary<NSString *, id> *details = @{
      @"sdkCode" : @(code),
      @"data" : RZPFilterPublicNativeData(data),
    };
    [self finishFlowWithTerminalError:[RZPNativeError
        errorWithCode:cancelled ? @"E_CANCELLED" : @"E_PAYMENT_FAILED"
              message:cancelled ? @"The payment was cancelled."
                                : @"Razorpay could not complete the payment."
              details:details]];
  });
}

- (void)flowSettlementDidResolveForFlowID:(NSObject *)flowID
{
  if (self.activeFlowID != flowID) {
    return;
  }
  [self resetFlow];
}

- (void)flowSettlementDidReject:(RZPNativeError *)error flowID:(NSObject *)flowID
{
  if (self.activeFlowID != flowID) {
    return;
  }
  RZPSettlement *stepSettlement = self.stepSettlement;
  RZPSettlement *terminalSettlement = self.terminalSettlement;
  self.stepSettlement = nil;
  self.terminalSettlement = nil;
  [self resetFlow];
  [stepSettlement reject:error];
  [terminalSettlement reject:error];
}

- (void)finishFlow
{
  if (self.flowSettlement == nil) {
    [self resetFlow];
    return;
  }
  self.state = RZPCardOTPStateFinishing;
  RZPSettlement *flowSettlement = self.flowSettlement;
  self.flowSettlement = nil;
  [flowSettlement resolve:@"{}"];
}

- (void)finishFlowWithTerminalError:(RZPNativeError *)error
{
  RZPSettlement *stepSettlement = self.stepSettlement;
  RZPSettlement *terminalSettlement = self.terminalSettlement;
  self.stepSettlement = nil;
  self.terminalSettlement = nil;
  self.activeStepID = nil;
  self.activeTerminalID = nil;
  [stepSettlement reject:error];
  [terminalSettlement reject:error];
  [self finishFlow];
}

- (void)resetFlow
{
  self.state = RZPCardOTPStateIdle;
  self.SDK = nil;
  self.flowSettlement = nil;
  self.stepSettlement = nil;
  self.terminalSettlement = nil;
  self.activeFlowID = nil;
  self.activeStepID = nil;
  self.activeTerminalID = nil;
}

- (void)resolve:(RZPSettlement *)settlement envelope:(NSDictionary<NSString *, id> *)envelope
{
  NSString *json = RZPSerializeCardOTPEnvelope(envelope);
  if (json == nil) {
    [settlement reject:[RZPNativeError errorWithCode:@"E_SDK"
                                             message:@"Razorpay returned an invalid card OTP response."]];
  } else {
    [settlement resolve:json];
  }
}

@end

@interface RZPCardOTPOperations ()

@property (nonatomic, strong) RZPCardOTPStateMachine *stateMachine;

@end

@implementation RZPCardOTPOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
{
  self = [super init];
  if (self != nil) {
    _stateMachine = [[RZPCardOTPStateMachine alloc]
        initWithSDKOwner:SDKOwner
        interactiveOperations:interactiveOperations];
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPCardOTPStateMachine *stateMachine = self.stateMachine;
  return @{
    RZPCardOTPCheckEligibilityOperation : ^(NSDictionary<NSString *, id> *payload,
                                            RZPSettlement *settlement) {
      [stateMachine checkEligibility:payload settlement:settlement];
    },
    RZPCardOTPGetDataOperation : ^(NSDictionary<NSString *, id> *payload,
                                   RZPSettlement *settlement) {
      [stateMachine getData:payload settlement:settlement];
    },
    RZPCardOTPSubmitOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [stateMachine submit:payload settlement:settlement];
    },
    RZPCardOTPResendOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [stateMachine resend:payload settlement:settlement];
    },
    RZPCardOTPRedirectOperation : ^(NSDictionary<NSString *, id> *payload,
                                    RZPSettlement *settlement) {
      [stateMachine redirect:payload settlement:settlement];
    },
    RZPCardOTPCancelOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [stateMachine cancel:payload settlement:settlement];
    },
  };
}

@end
