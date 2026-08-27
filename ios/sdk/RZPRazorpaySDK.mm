#import "RZPRazorpaySDK.h"

#import <RazorpayCore/RazorpayCore-Swift.h>
#import <RazorpayCustom/RazorpayCustom-Swift.h>

static void RZPAssertSDKMainThread(void)
{
  NSCAssert(NSThread.isMainThread, @"Razorpay SDK access must run on the main thread.");
}

@interface RZPProductionRazorpaySDK : NSObject <RZPRazorpaySDK>

- (instancetype)initWithCheckout:(RazorpayCheckout *)checkout;

@end

@implementation RZPProductionRazorpaySDK {
  RazorpayCheckout *_checkout;
  RZPRazorpayPaymentDelegate *_paymentDelegate;
}

- (void)getPaymentMethodsWithOptions:(NSDictionary<NSString *, id> *)options
                              success:(void (^)(NSDictionary<NSString *, id> *))success
                              failure:(dispatch_block_t)failure
{
  RZPAssertSDKMainThread();
  [_checkout getPaymentMethodsWithOptions:options
                      withSuccessCallback:success
                       andFailureCallback:^(__unused NSString *error) {
                         failure();
                       }];
}

- (void)getRecommendedInstrumentsWithOptions:(NSDictionary<NSString *, id> *)options
                                      success:(void (^)(NSDictionary<NSString *, id> *))success
                                      failure:(dispatch_block_t)failure
{
  RZPAssertSDKMainThread();
  [_checkout getRecommendedInstrumentsWithOptions:options
                              withSuccessCallback:success
                               andFailureCallback:^(__unused NSString *error) {
                                 failure();
                               }];
}

- (void)getSubscriptionAmountWithSubscriptionID:(NSString *)subscriptionID
                                        success:(void (^)(uint64_t))success
                                        failure:(dispatch_block_t)failure
{
  RZPAssertSDKMainThread();
  [_checkout getSubscriptionAmountWithHavingSubscriptionId:subscriptionID
                                       withSuccessCallback:success
                                        andFailureCallback:^(__unused NSString *error) {
                                          failure();
                                        }];
}

- (void)getSubscriptionAmountWithOptions:(NSDictionary<NSString *, id> *)options
                                  success:(void (^)(uint64_t))success
                                  failure:(dispatch_block_t)failure
{
  RZPAssertSDKMainThread();
  [_checkout getSubscriptionAmountWithOptions:options
                          withSuccessCallback:success
                           andFailureCallback:^(__unused NSString *error) {
                             failure();
                           }];
}

- (void)validateVPA:(NSString *)VPA
            success:(void (^)(NSDictionary<NSString *, id> *))success
            failure:(void (^)(NSDictionary<NSString *, id> *))failure
{
  RZPAssertSDKMainThread();
  [_checkout isValidVpa:VPA withSuccessCallback:success withFailure:failure];
}

- (BOOL)isCardValid:(NSString *)cardNumber
{
  RZPAssertSDKMainThread();
  return [_checkout isCardValid:cardNumber];
}

- (NSString *)cardNetworkForNumber:(NSString *)cardNumber
{
  RZPAssertSDKMainThread();
  return [_checkout getCardNetworkFromCardNumber:cardNumber];
}

- (NSInteger)cardNetworkLength:(NSString *)network
{
  RZPAssertSDKMainThread();
  return [_checkout getCardNetworkLengthOfNetwork:network];
}

- (NSURL *)bankLogoURLForCode:(NSString *)bankCode
{
  RZPAssertSDKMainThread();
  return [_checkout getBankLogoWithHavingBankCode:bankCode];
}

- (NSURL *)walletLogoURLForName:(NSString *)walletName
{
  RZPAssertSDKMainThread();
  return [_checkout getWalletLogoWithHavingWalletName:walletName];
}

- (NSURL *)walletSquareLogoURLForName:(NSString *)walletName
{
  RZPAssertSDKMainThread();
  return [_checkout getWalletSqLogoWithHavingWalletName:walletName];
}

- (void)authorize:(NSDictionary<NSString *, id> *)options
{
  RZPAssertSDKMainThread();
  [_checkout authorize:options];
}

- (void)payWithCred:(NSDictionary<NSString *, id> *)options
             success:(void (^)(id _Nullable))success
             failure:(void (^)(id _Nullable))failure
{
  RZPAssertSDKMainThread();
  [_checkout payWithCredWithOptions:options
                 withSuccessCallback:^(NSDictionary *data) {
                   success(data);
                 }
                  andFailureCallback:^(NSString *message) {
                    failure(message);
                  }];
}

- (void)payWithExternalPaymentEntities:(NSArray<id> *)entities
                               options:(NSDictionary<NSString *, id> *)options
{
  RZPAssertSDKMainThread();
  [_checkout payWithExternalPaymentEntityWithOptions:options
                          arrExternalPaymentEntities:(NSArray<id<PluginPaymentDelegate>> *)entities];
}

- (void)getCardFlowsWithOptions:(NSDictionary<NSString *, id> *)options
                       callback:(void (^)(BOOL))callback
{
  RZPAssertSDKMainThread();
  [_checkout getCardFlows:options withCallback:callback];
}

- (void)getCardOTPDataWithResponse:(void (^)(BOOL))response
{
  RZPAssertSDKMainThread();
  [_checkout getCardOtpDataWithResponse:response];
}

- (void)submitOTP:(NSString *)OTP
{
  RZPAssertSDKMainThread();
  [_checkout submitOtpWithOtp:OTP];
}

- (void)resendOTPWithResponse:(void (^)(BOOL))response
{
  RZPAssertSDKMainThread();
  [_checkout resendOtpWithResponse:response];
}

- (void)redirectToBankPage
{
  RZPAssertSDKMainThread();
  [_checkout redirectToBankPage];
}

- (void)userCancelledPayment
{
  RZPAssertSDKMainThread();
  [_checkout userCancelledPayment];
}

- (void)setPaymentDelegate:(RZPRazorpayPaymentDelegate *)delegate
{
  RZPAssertSDKMainThread();
  _paymentDelegate = delegate;
  [_checkout setDelegate:(id<RazorpayPaymentCompletionProtocol>)delegate];
}

- (instancetype)initWithCheckout:(RazorpayCheckout *)checkout
{
  self = [super init];
  if (self != nil) {
    _checkout = checkout;
  }
  return self;
}

- (void)close
{
  RZPAssertSDKMainThread();
  RazorpayCheckout *checkout = _checkout;
  _checkout = nil;
  _paymentDelegate = nil;
  [checkout close];
}

- (void)dealloc
{
  if (_checkout == nil) {
    return;
  }

  if (NSThread.isMainThread) {
    [self close];
    return;
  }

  RazorpayCheckout *checkout = _checkout;
  _checkout = nil;
  dispatch_async(dispatch_get_main_queue(), ^{
    [checkout close];
  });
}

@end

@implementation RZPProductionRazorpaySDKFactory

- (void)getUPIAppsRecurring:(BOOL)recurring
                    handler:(void (^)(NSArray<NSDictionary<NSString *, id> *> *))handler
{
  RZPAssertSDKMainThread();
  if (recurring) {
    [RazorpayCheckout getAppsWhichSupportUpiRecurringWithHandler:handler];
  } else {
    [RazorpayCheckout getAppsWhichSupportUpiWithHandler:handler];
  }
}

- (id<RZPRazorpaySDK>)createNonInteractiveSDKWithKeyID:(NSString *)keyID
{
  RZPAssertSDKMainThread();
  RazorpayCheckout *checkout = [RazorpayCheckout initWithKey:keyID];
  return [[RZPProductionRazorpaySDK alloc] initWithCheckout:checkout];
}

- (id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                           delegate:(RZPRazorpayPaymentDelegate *)delegate
                                            webView:(WKWebView *)webView
                                              error:(NSError **)error
{
  RZPAssertSDKMainThread();
  @try {
    RazorpayCheckout *checkout = [RazorpayCheckout
        initWithKey:keyID
        andDelegate:(id<RazorpayPaymentCompletionProtocol>)delegate
        withPaymentWebView:webView];
    if (checkout == nil) {
      if (error != nil) {
        *error = [NSError errorWithDomain:@"RazorpayCustomUI"
                                     code:1
                                 userInfo:nil];
      }
      return nil;
    }
    return [[RZPProductionRazorpaySDK alloc] initWithCheckout:checkout];
  } @catch (__unused NSException *exception) {
    if (error != nil) {
      *error = [NSError errorWithDomain:@"RazorpayCustomUI"
                                   code:1
                               userInfo:nil];
    }
    return nil;
  }
}

- (id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                           delegate:(RZPRazorpayPaymentDelegate *)delegate
                                            webView:(WKWebView *)webView
                                    amazonPayPlugin:(id)amazonPayPlugin
                                              error:(NSError **)error
{
  RZPAssertSDKMainThread();
  @try {
    RazorpayCheckout *checkout = [RazorpayCheckout
        initWithKey:keyID
        andDelegate:(id<RazorpayPaymentCompletionProtocol>)delegate
        withPaymentWebView:webView
        AmazonpayPlugin:(id<AmazonWalletPaylaterProtocol>)amazonPayPlugin];
    if (checkout == nil) {
      if (error != nil) {
        *error = [NSError errorWithDomain:@"RazorpayCustomUI" code:1 userInfo:nil];
      }
      return nil;
    }
    return [[RZPProductionRazorpaySDK alloc] initWithCheckout:checkout];
  } @catch (__unused NSException *exception) {
    if (error != nil) {
      *error = [NSError errorWithDomain:@"RazorpayCustomUI" code:1 userInfo:nil];
    }
    return nil;
  }
}

@end
