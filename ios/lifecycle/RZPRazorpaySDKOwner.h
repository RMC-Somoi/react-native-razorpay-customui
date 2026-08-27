#import <UIKit/UIKit.h>

#import "../sdk/RZPRazorpaySDK.h"
#import "RZPSettlement.h"

NS_ASSUME_NONNULL_BEGIN

typedef UIViewController *_Nullable (^RZPPresenterProvider)(void);

@interface RZPRazorpaySDKOwner : NSObject

- (instancetype)initWithPresenterProvider:(RZPPresenterProvider)presenterProvider
                                   factory:(id<RZPRazorpaySDKFactory>)factory
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (nullable id<RZPRazorpaySDK>)acquireNonInteractiveSDKWithKeyID:(NSString *)keyID
                                                           error:(RZPNativeError *_Nullable *_Nullable)error;
- (nullable id<RZPRazorpaySDK>)acquireInteractiveSDKWithKeyID:(NSString *)keyID
                                                     delegate:(RZPRazorpayPaymentDelegate *)delegate
                                                      webView:(WKWebView *)webView
                                                        error:(RZPNativeError *_Nullable *_Nullable)error;
- (BOOL)ownsInteractiveHostInWindow:(UIWindow *)window;
- (void)releaseInteractiveSDK;
- (void)invalidate;

@end

NS_ASSUME_NONNULL_END
