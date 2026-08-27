#import "RZPRazorpaySDKOwner.h"

static void RZPAssertSDKOwnerMainThread(void)
{
  NSCAssert(NSThread.isMainThread,
            @"Razorpay SDK ownership and presenter access must run on the main thread.");
}

@interface RZPRazorpaySDKOwner ()

@property (nonatomic, copy) RZPPresenterProvider presenterProvider;
@property (nonatomic, strong) id<RZPRazorpaySDKFactory> factory;
@property (nonatomic, weak, nullable) UIViewController *presenter;
@property (nonatomic, weak, nullable) UIWindow *presenterWindow;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> interactiveSDK;
@property (nonatomic, strong, nullable) RZPRazorpayPaymentDelegate *paymentDelegate;
@property (nonatomic, strong, nullable) WKWebView *webView;
@property (nonatomic, assign) BOOL invalidated;

@end

@implementation RZPRazorpaySDKOwner

- (instancetype)initWithPresenterProvider:(RZPPresenterProvider)presenterProvider
                                   factory:(id<RZPRazorpaySDKFactory>)factory
{
  self = [super init];
  if (self != nil) {
    _presenterProvider = [presenterProvider copy];
    _factory = factory;
  }
  return self;
}

- (id<RZPRazorpaySDK>)acquireNonInteractiveSDKWithKeyID:(NSString *)keyID
                                                  error:(RZPNativeError **)error
{
  RZPAssertSDKOwnerMainThread();
  if (self.invalidated) {
    [self setUnavailableError:error message:@"The React Native bridge is no longer available."];
    return nil;
  }

  @try {
    id<RZPRazorpaySDK> SDK = [self.factory createNonInteractiveSDKWithKeyID:keyID];
    if (SDK == nil && error != nil) {
      *error = [self SDKConfigurationError];
    }
    return SDK;
  } @catch (__unused NSException *exception) {
    if (error != nil) {
      *error = [self SDKConfigurationError];
    }
    return nil;
  }
}

- (id<RZPRazorpaySDK>)acquireInteractiveSDKWithKeyID:(NSString *)keyID
                                            delegate:(RZPRazorpayPaymentDelegate *)delegate
                                             webView:(WKWebView *)webView
                                               error:(RZPNativeError **)error
{
  RZPAssertSDKOwnerMainThread();
  if (self.invalidated) {
    [self setUnavailableError:error message:@"The React Native bridge is no longer available."];
    return nil;
  }
  if (self.interactiveSDK != nil) {
    if (error != nil) {
      *error = [RZPNativeError errorWithCode:@"E_BUSY"
                                     message:@"Another interactive payment is already active."];
    }
    return nil;
  }

  UIViewController *presenter = self.presenterProvider();
  if (presenter == nil) {
    [self setUnavailableError:error message:@"An active iOS view controller is required."];
    return nil;
  }

  NSError *configurationError = nil;
  id<RZPRazorpaySDK> SDK = nil;
  @try {
    SDK = [self.factory createInteractiveSDKWithKeyID:keyID
                                             delegate:delegate
                                              webView:webView
                                                error:&configurationError];
  } @catch (__unused NSException *exception) {
    SDK = nil;
  }
  if (SDK == nil) {
    if (error != nil) {
      *error = [self SDKConfigurationError];
    }
    return nil;
  }

  self.interactiveSDK = SDK;
  self.presenter = presenter;
  self.presenterWindow = presenter.view.window;
  self.paymentDelegate = delegate;
  self.webView = webView;
  webView.frame = presenter.view.bounds;
  webView.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
  [presenter.view addSubview:webView];
  return SDK;
}

- (BOOL)ownsInteractiveHostInWindow:(UIWindow *)window
{
  RZPAssertSDKOwnerMainThread();
  return self.interactiveSDK != nil && self.presenterWindow == window;
}

- (void)releaseInteractiveSDK
{
  RZPAssertSDKOwnerMainThread();
  [self releaseInteractiveSDKOwnedReferences];
}

- (void)invalidate
{
  RZPAssertSDKOwnerMainThread();
  self.invalidated = YES;
  [self releaseInteractiveSDKOwnedReferences];
}

- (void)releaseInteractiveSDKOwnedReferences
{
  id<RZPRazorpaySDK> SDK = self.interactiveSDK;
  WKWebView *webView = self.webView;
  self.interactiveSDK = nil;
  self.presenter = nil;
  self.presenterWindow = nil;
  self.paymentDelegate = nil;
  self.webView = nil;
  [webView stopLoading];
  [webView removeFromSuperview];
  @try {
    [SDK close];
  } @catch (__unused NSException *exception) {
    // References are dropped even if the SDK's best-effort close fails.
  }
}

- (void)setUnavailableError:(RZPNativeError **)error message:(NSString *)message
{
  if (error != nil) {
    *error = [RZPNativeError errorWithCode:@"E_UNAVAILABLE" message:message];
  }
}

- (RZPNativeError *)SDKConfigurationError
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"The iOS SDK could not configure the operation."];
}

@end
