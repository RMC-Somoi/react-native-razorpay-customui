#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

typedef void (^RZPPluginCompletion)(id _Nullable data, id _Nullable error);

@protocol RZPExternalPaymentEntity <NSObject>
- (id)razorpayPluginPaymentDelegate;
@optional
- (void)destroy;
@end

@protocol RZPAmazonPayAdapter <NSObject>
- (id)razorpayAmazonPayPlugin;
@optional
- (void)destroy;
@end

@protocol RZPUPITurboAdapter <NSObject>
- (void)initializeWithToken:(NSString *)token
                    payload:(NSDictionary<NSString *, id> *)payload
                 completion:(RZPPluginCompletion)completion;
- (void)updateSessionWithToken:(NSString *)token
                       payload:(NSDictionary<NSString *, id> *)payload
                    completion:(RZPPluginCompletion)completion;
- (void)accountsWithAction:(NSString *)action
                   payload:(NSDictionary<NSString *, id> *)payload
                completion:(RZPPluginCompletion)completion;
- (void)balanceWithAction:(NSString *)action
                  payload:(NSDictionary<NSString *, id> *)payload
               completion:(RZPPluginCompletion)completion;
- (void)pinWithAction:(NSString *)action
              payload:(NSDictionary<NSString *, id> *)payload
           completion:(RZPPluginCompletion)completion;
- (void)tpvWithAction:(NSString *)action
              payload:(NSDictionary<NSString *, id> *)payload
           completion:(RZPPluginCompletion)completion;
- (void)mandatesWithAction:(NSString *)action
                   payload:(NSDictionary<NSString *, id> *)payload
                completion:(RZPPluginCompletion)completion;
- (nullable id)razorpayPaymentPlugin;
- (void)clearWithCompletion:(RZPPluginCompletion)completion;
- (void)destroy;
@optional
- (void)destroySessionWithCompletion:(RZPPluginCompletion)completion;
@end

@interface RZPNativePluginRegistry : NSObject

+ (instancetype)sharedRegistry;

- (void)registerExternalPaymentEntity:(id<RZPExternalPaymentEntity>)entity forID:(NSString *)entityID;
- (void)unregisterExternalPaymentEntityForID:(NSString *)entityID;
- (nullable id<RZPExternalPaymentEntity>)externalPaymentEntityForID:(NSString *)entityID;

- (void)registerAmazonPayAdapter:(id<RZPAmazonPayAdapter>)adapter;
- (void)unregisterAmazonPayAdapter;
- (nullable id<RZPAmazonPayAdapter>)amazonPayAdapter;

- (void)registerUPITurboAdapter:(id<RZPUPITurboAdapter>)adapter;
- (void)unregisterUPITurboAdapter;
- (nullable id<RZPUPITurboAdapter>)upiTurboAdapter;

- (void)invalidate;

@end

NS_ASSUME_NONNULL_END
