#import <UIKit/UIKit.h>

#import "../../dispatch/RZPOperationDispatcher.h"
#import "../../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../../lifecycle/RZPSettlement.h"
#import "../../lifecycle/RZPRazorpaySDKOwner.h"
#import "../../plugins/RZPNativePluginRegistry.h"
#import "../../sdk/RZPRazorpaySDK.h"

NS_ASSUME_NONNULL_BEGIN

@class RZPUPITurboOperations;
@class RZPWalletOperations;
@class RZPExternalPaymentOperations;

@interface RZPRecordingSettlementTarget : NSObject <RZPSettlementTarget>

@property (nonatomic, copy, nullable) NSString *value;
@property (nonatomic, strong, nullable) RZPNativeError *error;
@property (nonatomic, assign) NSUInteger settlementCount;

@end


@interface RZPFakeRazorpaySDK : NSObject <RZPRazorpaySDK>

@property (nonatomic, copy) NSString *keyID;
@property (nonatomic, assign, getter=isInteractive) BOOL interactive;
@property (nonatomic, assign) NSUInteger closeCount;
@property (nonatomic, assign) BOOL throwOnClose;
@property (nonatomic, strong, nullable) RZPRazorpayPaymentDelegate *paymentDelegate;
@property (nonatomic, strong, nullable) WKWebView *webView;
@property (nonatomic, strong) NSDictionary<NSString *, id> *paymentMethods;
@property (nonatomic, assign) BOOL failPaymentMethods;
@property (nonatomic, assign) BOOL holdPaymentMethods;
@property (nonatomic, copy, nullable) void (^paymentMethodsSuccess)(NSDictionary<NSString *, id> *);
@property (nonatomic, copy, nullable) dispatch_block_t paymentMethodsFailure;
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *lastPaymentMethodOptions;
@property (nonatomic, strong) NSDictionary<NSString *, id> *recommendations;
@property (nonatomic, assign) BOOL failRecommendations;
@property (nonatomic, assign) BOOL holdRecommendations;
@property (nonatomic, copy, nullable) void (^recommendationsSuccess)(NSDictionary<NSString *, id> *);
@property (nonatomic, copy, nullable) dispatch_block_t recommendationsFailure;
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *lastRecommendationOptions;
@property (nonatomic, assign) uint64_t subscriptionAmount;
@property (nonatomic, assign) BOOL failSubscriptionAmount;
@property (nonatomic, copy, nullable) NSString *lastSubscriptionID;
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *lastSubscriptionOptions;
@property (nonatomic, strong) NSDictionary<NSString *, id> *VPAData;
@property (nonatomic, strong) NSDictionary<NSString *, id> *VPAFailureData;
@property (nonatomic, assign) BOOL failVPA;
@property (nonatomic, copy, nullable) NSString *lastVPA;
@property (nonatomic, assign) BOOL cardValid;
@property (nonatomic, copy) NSString *cardNetwork;
@property (nonatomic, assign) NSInteger cardNetworkLength;
@property (nonatomic, strong, nullable) NSURL *bankLogoURL;
@property (nonatomic, strong, nullable) NSURL *walletLogoURL;
@property (nonatomic, strong, nullable) NSURL *walletSquareLogoURL;
@property (nonatomic, copy, nullable) NSString *lastBankLogoCode;
@property (nonatomic, copy, nullable) NSString *lastWalletLogoName;
@property (nonatomic, copy, nullable) NSString *lastWalletSquareLogoName;
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *authorizedOptions;
@property (nonatomic, assign) NSUInteger authorizeCount;
@property (nonatomic, assign) BOOL throwOnAuthorize;
@property (nonatomic, strong, nullable) id credSuccessData;
@property (nonatomic, strong, nullable) id credFailureMessage;
@property (nonatomic, assign) BOOL failCredPayment;
@property (nonatomic, assign) BOOL holdCredPayment;
@property (nonatomic, copy, nullable) void (^credSuccess)(id _Nullable);
@property (nonatomic, copy, nullable) void (^credFailure)(id _Nullable);
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *credOptions;
@property (nonatomic, assign) NSUInteger credPaymentCount;
@property (nonatomic, assign) BOOL throwOnCredPayment;
@property (nonatomic, strong, nullable) NSArray<id> *externalPaymentEntities;
@property (nonatomic, strong, nullable) id amazonPayPlugin;
@property (nonatomic, strong, nullable) NSDictionary<NSString *, id> *cardFlowOptions;
@property (nonatomic, copy, nullable) void (^cardFlowCallback)(BOOL);
@property (nonatomic, copy, nullable) void (^cardOTPDataResponse)(BOOL);
@property (nonatomic, copy, nullable) NSString *submittedOTP;
@property (nonatomic, assign) NSUInteger submitOTPCount;
@property (nonatomic, copy, nullable) void (^resendOTPResponse)(BOOL);
@property (nonatomic, assign) NSUInteger redirectToBankPageCount;
@property (nonatomic, assign) NSUInteger userCancelledPaymentCount;
@property (nonatomic, assign) BOOL throwOnCardFlow;
@property (nonatomic, assign) BOOL throwOnCardOTPData;
@property (nonatomic, assign) BOOL throwOnSubmitOTP;
@property (nonatomic, assign) BOOL throwOnResendOTP;
@property (nonatomic, assign) BOOL throwOnRedirectToBankPage;

@end


@interface RZPFakeRazorpaySDKFactory : NSObject <RZPRazorpaySDKFactory>

@property (nonatomic, strong) NSMutableArray<RZPFakeRazorpaySDK *> *instances;
@property (nonatomic, strong) NSArray<NSDictionary<NSString *, id> *> *UPIApps;
@property (nonatomic, assign) BOOL lastUPIRecurring;
@property (nonatomic, assign) BOOL holdUPIApps;
@property (nonatomic, copy, nullable) void (^UPIAppsHandler)(NSArray<NSDictionary<NSString *, id> *> *);
@property (nonatomic, strong) NSDictionary<NSString *, id> *nonInteractivePaymentMethods;
@property (nonatomic, assign) BOOL nonInteractivePaymentMethodsFailure;
@property (nonatomic, assign) BOOL holdNonInteractivePaymentMethods;
@property (nonatomic, strong) NSDictionary<NSString *, id> *nonInteractiveRecommendations;
@property (nonatomic, assign) BOOL nonInteractiveRecommendationsFailure;
@property (nonatomic, assign) BOOL holdNonInteractiveRecommendations;
@property (nonatomic, assign) uint64_t nonInteractiveSubscriptionAmount;
@property (nonatomic, assign) BOOL nonInteractiveSubscriptionAmountFailure;
@property (nonatomic, strong) NSDictionary<NSString *, id> *nonInteractiveVPAData;
@property (nonatomic, strong) NSDictionary<NSString *, id> *nonInteractiveVPAFailureData;
@property (nonatomic, assign) BOOL nonInteractiveVPAFailure;
@property (nonatomic, assign) BOOL nonInteractiveCardValid;
@property (nonatomic, copy) NSString *nonInteractiveCardNetwork;
@property (nonatomic, assign) NSInteger nonInteractiveCardNetworkLength;
@property (nonatomic, strong, nullable) NSURL *nonInteractiveBankLogoURL;
@property (nonatomic, strong, nullable) NSURL *nonInteractiveWalletLogoURL;
@property (nonatomic, strong, nullable) NSURL *nonInteractiveWalletSquareLogoURL;
@property (nonatomic, strong, nullable) id interactiveCredSuccessData;
@property (nonatomic, strong, nullable) id interactiveCredFailureMessage;
@property (nonatomic, assign) BOOL interactiveCredFailure;
@property (nonatomic, assign) BOOL interactiveCredHold;
@property (nonatomic, assign) BOOL interactiveAuthorizeThrows;
@property (nonatomic, assign) BOOL interactiveCredThrows;
@property (nonatomic, strong, nullable) id interactiveAmazonPayPlugin;
@property (nonatomic, assign) BOOL interactiveCardFlowThrows;
@property (nonatomic, assign) BOOL interactiveCardOTPDataThrows;
@property (nonatomic, assign) BOOL interactiveSubmitOTPThrows;
@property (nonatomic, assign) BOOL interactiveResendOTPThrows;
@property (nonatomic, assign) BOOL interactiveRedirectToBankPageThrows;

@end


@interface RZPFakeAmazonPayAdapter : NSObject <RZPAmazonPayAdapter>
@property (nonatomic, strong) id plugin;
@property (nonatomic, assign) NSUInteger destroyCount;
@end


@interface RZPFakeExternalPaymentEntity : NSObject <RZPExternalPaymentEntity>
@property (nonatomic, strong) id plugin;
@property (nonatomic, assign) NSUInteger destroyCount;
@end


@interface RZPFakeUPITurboAdapter : NSObject <RZPUPITurboAdapter>
@property (nonatomic, strong) id paymentPlugin;
@property (nonatomic, copy, nullable) NSString *lastToken;
@property (nonatomic, copy, nullable) NSString *lastAction;
@property (nonatomic, copy, nullable) NSDictionary<NSString *, id> *lastPayload;
@property (nonatomic, assign) NSUInteger actionCount;
@property (nonatomic, assign) NSUInteger clearCount;
@property (nonatomic, assign) NSUInteger destroyCount;
@property (nonatomic, assign) NSUInteger destroySessionCount;
@property (nonatomic, assign) BOOL holdNextCompletion;
@property (nonatomic, assign) BOOL throwNextCall;
@property (nonatomic, copy, nullable) RZPPluginCompletion pendingCompletion;
@end


@interface RZPWalletTestContext : NSObject
@property (nonatomic, strong) RZPFakeRazorpaySDKFactory *factory;
@property (nonatomic, strong) RZPRazorpaySDKOwner *owner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *coordinator;
@property (nonatomic, strong) RZPOperationDispatcher *dispatcher;
@property (nonatomic, strong) RZPNativePluginRegistry *registry;
@property (nonatomic, strong) RZPWalletOperations *walletOperations;
@property (nonatomic, strong) RZPExternalPaymentOperations *externalPaymentOperations;
@property (nonatomic, strong) RZPUPITurboOperations *upiTurboOperations;
@end

RZPWalletTestContext *RZPCreateWalletTestContext(RZPNativePluginRegistry *registry);
RZPWalletTestContext *RZPCreateWalletTestContextWithTimeout(
    RZPFakeUPITurboAdapter *adapter,
    dispatch_block_t _Nullable *_Nullable timeoutAction);


@interface RZPFakePaymentCallbackTarget : NSObject <RZPRazorpayPaymentCallbackTarget>

@property (nonatomic, strong, nullable) id paymentID;
@property (nonatomic, strong, nullable) id successData;
@property (nonatomic, assign) int32_t errorCode;
@property (nonatomic, strong, nullable) id errorDescription;
@property (nonatomic, strong, nullable) id errorData;

@end

NS_ASSUME_NONNULL_END
