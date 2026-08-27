#import <Foundation/Foundation.h>
#import <WebKit/WebKit.h>

#import "RZPRazorpayPaymentDelegate.h"

NS_ASSUME_NONNULL_BEGIN

@protocol RZPRazorpaySDK <NSObject>

- (void)getPaymentMethodsWithOptions:(nullable NSDictionary<NSString *, id> *)options
                              success:(void (^)(NSDictionary<NSString *, id> *methods))success
                              failure:(dispatch_block_t)failure;
- (void)getRecommendedInstrumentsWithOptions:(NSDictionary<NSString *, id> *)options
                                      success:(void (^)(NSDictionary<NSString *, id> *recommendations))success
                                      failure:(dispatch_block_t)failure;
- (void)getSubscriptionAmountWithSubscriptionID:(NSString *)subscriptionID
                                        success:(void (^)(uint64_t amount))success
                                        failure:(dispatch_block_t)failure;
- (void)getSubscriptionAmountWithOptions:(NSDictionary<NSString *, id> *)options
                                  success:(void (^)(uint64_t amount))success
                                  failure:(dispatch_block_t)failure;
- (void)validateVPA:(NSString *)VPA
            success:(void (^)(NSDictionary<NSString *, id> *data))success
            failure:(void (^)(NSDictionary<NSString *, id> *data))failure;
- (BOOL)isCardValid:(NSString *)cardNumber;
- (NSString *)cardNetworkForNumber:(NSString *)cardNumber;
- (NSInteger)cardNetworkLength:(NSString *)network;
- (nullable NSURL *)bankLogoURLForCode:(NSString *)bankCode;
- (nullable NSURL *)walletLogoURLForName:(NSString *)walletName;
- (nullable NSURL *)walletSquareLogoURLForName:(NSString *)walletName;
- (void)authorize:(NSDictionary<NSString *, id> *)options;
- (void)payWithCred:(NSDictionary<NSString *, id> *)options
             success:(void (^)(id _Nullable data))success
             failure:(void (^)(id _Nullable message))failure;
- (void)payWithExternalPaymentEntities:(NSArray<id> *)entities
                               options:(NSDictionary<NSString *, id> *)options;
- (void)getCardFlowsWithOptions:(NSDictionary<NSString *, id> *)options
                       callback:(void (^)(BOOL isEligible))callback;
- (void)getCardOTPDataWithResponse:(void (^)(BOOL isAvailable))response;
- (void)submitOTP:(NSString *)OTP;
- (void)resendOTPWithResponse:(void (^)(BOOL didResend))response;
- (void)redirectToBankPage;
- (void)userCancelledPayment;
- (void)setPaymentDelegate:(RZPRazorpayPaymentDelegate *)delegate;
- (void)close;

@end

@protocol RZPRazorpaySDKFactory <NSObject>

- (nullable id<RZPRazorpaySDK>)createNonInteractiveSDKWithKeyID:(NSString *)keyID;
- (nullable id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                                    delegate:(RZPRazorpayPaymentDelegate *)delegate
                                                     webView:(WKWebView *)webView
                                                       error:(NSError *_Nullable *_Nullable)error;
- (nullable id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                                    delegate:(RZPRazorpayPaymentDelegate *)delegate
                                                     webView:(WKWebView *)webView
                                             amazonPayPlugin:(id)amazonPayPlugin
                                                       error:(NSError *_Nullable *_Nullable)error;
- (void)getUPIAppsRecurring:(BOOL)recurring
                    handler:(void (^)(NSArray<NSDictionary<NSString *, id> *> *apps))handler;

@end

@interface RZPProductionRazorpaySDKFactory : NSObject <RZPRazorpaySDKFactory>
@end

NS_ASSUME_NONNULL_END
